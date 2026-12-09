package com.tk.gun.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.tk.gun.TkGun;
import net.minecraft.client.gl.Framebuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.lang.reflect.Method;

/**
 * Enables stencil testing on Minecraft's main framebuffer for foreground
 * slash-hit and kill-spark rendering.
 *
 * <p>Prefers NeoForge's native {@code RenderTarget#enableStencil()} (which
 * allocates a combined {@code GL_DEPTH24_STENCIL8} buffer supported by all
 * drivers), falling back to a standalone stencil renderbuffer only when that
 * API is unavailable.</p>
 */
final class SlashHitStencilBuffer {
	private static final int INVALID = -1;

	private static boolean nativeChecked;
	private static Method nativeIsStencilEnabled;
	private static Method nativeEnableStencil;
	private static int prewarmedFbo = INVALID;
	private static boolean pendingNativeEnable;

	private static int attachedFbo = INVALID;
	private static int renderbuffer = INVALID;
	private static int width = INVALID;
	private static int height = INVALID;
	private static int failedFbo = INVALID;
	private static int failedWidth = INVALID;
	private static int failedHeight = INVALID;
	private static boolean active;
	private static int previousFbo;

	private SlashHitStencilBuffer() {
	}

	static boolean begin(Framebuffer framebuffer) {
		if (framebuffer == null || framebuffer.fbo < 0) {
			return false;
		}
		previousFbo = GlStateManager.getBoundFramebuffer();
		if (!ensureAttached(framebuffer)) {
			restoreFramebuffer(previousFbo);
			return false;
		}
		if (GlStateManager.getBoundFramebuffer() != framebuffer.fbo) {
			GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER,
					framebuffer.fbo);
		}
		GL11.glEnable(GL11.GL_STENCIL_TEST);
		GlStateManager._stencilMask(0xFF);
		GL11.glClearStencil(0);
		GL11.glClear(GL11.GL_STENCIL_BUFFER_BIT);
		active = true;
		return true;
	}

	static void end() {
		if (!active) {
			return;
		}
		GL11.glDisable(GL11.GL_STENCIL_TEST);
		GlStateManager._stencilMask(0xFF);
		GlStateManager._stencilFunc(GL11.GL_ALWAYS, 0, 0xFF);
		GlStateManager._stencilOp(GL11.GL_KEEP, GL11.GL_KEEP,
				GL11.GL_KEEP);
		active = false;
		restoreFramebuffer(previousFbo);
	}

	/**
	 * Safely pre-enables NeoForge's native stencil buffer on the main
	 * framebuffer outside world rendering (on client tick). Calling
	 * {@code RenderTarget#enableStencil()} mid-frame inside
	 * {@code AFTER_ENTITIES} triggers {@code RenderTarget#resize}, which wipes
	 * the active main framebuffer to solid black for one frame on the first hit
	 * after launch.
	 */
	static void prewarmMainFramebuffer(net.minecraft.client.MinecraftClient client) {
		if (client == null) {
			return;
		}
		Framebuffer fb = client.getFramebuffer();
		if (fb == null || fb.fbo < 0) {
			return;
		}
		if (!pendingNativeEnable && prewarmedFbo == fb.fbo) {
			return;
		}
		ensureNativeMethods(fb);
		if (nativeIsStencilEnabled == null || nativeEnableStencil == null) {
			prewarmedFbo = fb.fbo;
			pendingNativeEnable = false;
			return;
		}
		try {
			if (!Boolean.TRUE.equals(nativeIsStencilEnabled.invoke(fb))) {
				nativeEnableStencil.invoke(fb);
			}
			prewarmedFbo = fb.fbo;
			pendingNativeEnable = false;
		} catch (Throwable t) {
			nativeIsStencilEnabled = null;
			nativeEnableStencil = null;
			pendingNativeEnable = false;
		}
	}

	private static void ensureNativeMethods(Framebuffer framebuffer) {
		if (nativeChecked) {
			return;
		}
		nativeChecked = true;
		try {
			Class<?> cls = framebuffer.getClass();
			nativeIsStencilEnabled = cls.getMethod("isStencilEnabled");
			nativeEnableStencil = cls.getMethod("enableStencil");
		} catch (ReflectiveOperationException ignored) {
			nativeIsStencilEnabled = null;
			nativeEnableStencil = null;
		}
	}

	private static boolean tryNativeNeoForgeStencil(Framebuffer framebuffer) {
		ensureNativeMethods(framebuffer);
		if (nativeIsStencilEnabled == null || nativeEnableStencil == null) {
			return false;
		}
		try {
			boolean enabled = Boolean.TRUE.equals(
					nativeIsStencilEnabled.invoke(framebuffer));
			if (!enabled) {
				// Never call enableStencil() mid-frame: it resizes and clears
				// the main FBO to black. Defer to next client tick instead.
				pendingNativeEnable = true;
				return false;
			}
			return true;
		} catch (Throwable t) {
			nativeIsStencilEnabled = null;
			nativeEnableStencil = null;
			return false;
		}
	}

	private static boolean ensureAttached(Framebuffer framebuffer) {
		if (tryNativeNeoForgeStencil(framebuffer)) {
			return true;
		}
		if (pendingNativeEnable) {
			// Wait for prewarmMainFramebuffer() on the next client tick; fall
			// back cleanly to depth-tested rendering for this single frame.
			return false;
		}
		int fbo = framebuffer.fbo;
		int fboWidth = framebuffer.textureWidth;
		int fboHeight = framebuffer.textureHeight;
		if (attachedFbo == fbo && renderbuffer != INVALID
				&& width == fboWidth && height == fboHeight) {
			return true;
		}
		if (failedFbo == fbo && failedWidth == fboWidth
				&& failedHeight == fboHeight) {
			return false;
		}

		releaseAttachment();
		int previous = GlStateManager.getBoundFramebuffer();
		GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
		int stencil = GlStateManager.glGenRenderbuffers();
		GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, stencil);
		GlStateManager._glRenderbufferStorage(GL30.GL_RENDERBUFFER,
				GL30.GL_STENCIL_INDEX8, fboWidth, fboHeight);
		GlStateManager._glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER,
				GL30.GL_STENCIL_ATTACHMENT, GL30.GL_RENDERBUFFER, stencil);
		int status = GlStateManager.glCheckFramebufferStatus(
				GL30.GL_FRAMEBUFFER);
		if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
			GlStateManager._glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER,
					GL30.GL_STENCIL_ATTACHMENT, GL30.GL_RENDERBUFFER, 0);
			GlStateManager._glDeleteRenderbuffers(stencil);
			failedFbo = fbo;
			failedWidth = fboWidth;
			failedHeight = fboHeight;
			if (previous != fbo) {
				GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER,
						previous);
			}
			TkGun.LOGGER.warn(
					"[mechaniciancombat] slash-hit stencil unavailable "
							+ "(fbo={}, {}x{}, status=0x{}); "
							+ "falling back to depth-tested particles",
					fbo, fboWidth, fboHeight,
					Integer.toHexString(status));
			return false;
		}
		attachedFbo = fbo;
		renderbuffer = stencil;
		width = fboWidth;
		height = fboHeight;
		failedFbo = INVALID;
		if (previous != fbo) {
			GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, previous);
		}
		return true;
	}

	private static void releaseAttachment() {
		if (renderbuffer != INVALID) {
			GlStateManager._glDeleteRenderbuffers(renderbuffer);
		}
		attachedFbo = INVALID;
		renderbuffer = INVALID;
		width = INVALID;
		height = INVALID;
	}

	private static void restoreFramebuffer(int targetFbo) {
		if (targetFbo >= 0 && GlStateManager.getBoundFramebuffer() != targetFbo) {
			GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, targetFbo);
		}
	}
}
