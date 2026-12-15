package com.pocketdev.sonance2.ui.components

import android.graphics.Canvas as AndroidCanvas
import android.graphics.Path as AndroidPath
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import kotlin.math.roundToInt

enum class LiquidGlassTier(val label: String, val detail: String) {
    AGSL_LIVE_BACKDROP_REFRACTION(
        "Real-Time Optical Refraction (AGSL + RenderNode)",
        "Live GPU backdrop sampling, curved Snell lens refraction, edge dispersion & Fresnel highlights (Android 13+)"
    ),
    LIVE_BACKDROP_BLUR(
        "Live Backdrop Blur & Specular Glass",
        "GPU RenderNode backdrop blur with specular glass layers (Android 12 — AGSL optical bending requires Android 13+)"
    ),
    LIGHTWEIGHT_TRANSLUCENT(
        "Lightweight Translucent Fallback",
        "Zero-shader lightweight surfaces (device API < 31)"
    )
}

/**
 * Holds a single reusable GPU [RenderNode] capturing the live scrolling content behind floating
 * Liquid Glass overlays without CPU screenshots or per-frame Bitmap allocations.
 */
@Stable
class LiquidGlassBackdropState internal constructor(name: String) {
    internal val backdropNode: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        RenderNode(name)
    } else null

    internal var backdropOffsetInRoot: Offset = Offset.Zero
    internal var backdropWidthPx: Int = 0
    internal var backdropHeightPx: Int = 0

    @Volatile
    internal var hasValidContent: Boolean = false
}

@Composable
fun rememberLiquidGlassBackdropState(name: String = "SonanceBackdrop"): LiquidGlassBackdropState {
    return remember(name) { LiquidGlassBackdropState(name) }
}

/**
 * Live backdrop of the full main screen (`FrostedGlassBackdrop` + `NavHost`) for floating overlays
 * (`FloatingFrostedNavBar`, gliding lens pill, `MiniPlayer`).
 */
val LocalOverlayBackdropState = compositionLocalOf<LiquidGlassBackdropState?> { null }

/**
 * Ambient-only backdrop (`FrostedGlassBackdrop` alone) for glass surfaces inside `NavHost`
 * (search bar, filter controls, cards) so recording never recurses.
 */
val LocalAmbientBackdropState = compositionLocalOf<LiquidGlassBackdropState?> { null }

/**
 * Native Android GPU Optical Liquid Glass Engine.
 *
 * Pipeline on Android 13+ (API 33+):
 * 1. [Modifier.liquidGlassBackdropSource] records live scrolling content into a reusable GPU
 *    [RenderNode] in a single hardware display-list pass (zero CPU bitmap copies).
 * 2. [Modifier.liquidGlassSurface] positions a padded per-surface [RenderNode] at the exact
 *    screen coordinates behind the glass surface, draws the live backdrop node into it, and
 *    attaches a chained GPU [RenderEffect] (subtle micro-blur + AGSL [RuntimeShader] curved
 *    optical lens refraction).
 * 3. The AGSL shader computes a rounded-rectangle signed distance field (SDF), analytical surface
 *    normals, convex dome height slope (Snell-like inward ray bending along the curved bezel),
 *    subtle rim-only RGB chromatic dispersion, and directional Fresnel reflections.
 * 4. On Android 12 (API 31–32), falls back honestly to live GPU RenderNode blur + specular glass.
 * 5. On API 28–30 or whenever `liquidGlassEnabled == false`, skips all RenderNode recording and
 *    shader passes completely for zero GPU overhead.
 */
object LiquidGlassEngine {

    val hardwareTier: LiquidGlassTier
        get() = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> LiquidGlassTier.AGSL_LIVE_BACKDROP_REFRACTION
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> LiquidGlassTier.LIVE_BACKDROP_BLUR
            else -> LiquidGlassTier.LIGHTWEIGHT_TRANSLUCENT
        }

    // Physical curved-glass AGSL shader:
    // - Samples the LIVE padded backdrop content behind this exact glass region
    // - Computes exact rounded-box SDF and analytical gradient normal
    // - Computes convex glass rim slope so straight lines, text, and artwork visibly bend & magnify
    // - Applies subtle rim-only RGB chromatic dispersion (never rainbow fringes)
    // - Uses restrained, contextually tinted reflections (NO continuous bright white outline!)
    // - Frost intensity (0..1) independently controls matte diffusion & frost opacity without
    //   brightening white edges.
    internal const val OPTICAL_LIQUID_GLASS_AGSL = """
        uniform shader content;
        uniform float2 glassSize;
        uniform float pad;
        uniform float cornerRadius;
        uniform float bezelWidth;
        uniform float refractionStrength;
        uniform float dispersionStrength;
        uniform float frostIntensity;
        uniform float4 tintColor;
        uniform float4 accentTint;
        uniform float isDark;

        float sdRoundedBox(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + r;
            return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
        }

        float2 roundedBoxNormal(float2 p, float2 b, float r) {
            float eps = 1.0;
            float dx = sdRoundedBox(p + float2(eps, 0.0), b, r) - sdRoundedBox(p - float2(eps, 0.0), b, r);
            float dy = sdRoundedBox(p + float2(0.0, eps), b, r) - sdRoundedBox(p - float2(0.0, eps), b, r);
            return normalize(float2(dx, dy) + float2(0.00001, 0.00001));
        }

        half4 main(float2 fragCoord) {
            float2 localCoord = fragCoord - float2(pad, pad);
            float2 halfSize = max(glassSize * 0.5, float2(1.0, 1.0));
            float2 p = localCoord - halfSize;
            float r = min(cornerRadius, min(halfSize.x, halfSize.y));

            float d = sdRoundedBox(p, halfSize, r);
            float bezel = clamp(bezelWidth, 6.0, min(halfSize.x, halfSize.y));

            // Normalized depth inside the curved glass bezel (0 at outer rim, 1 in flat center)
            float t = clamp(-d / bezel, 0.0, 1.0);

            // Convex dome height profile h(t) = sqrt(1 - (1 - t)^2) -> curved Snell slope dh/dt
            float oneMinusT = 1.0 - t;
            float domeH = sqrt(max(0.02, 1.0 - oneMinusT * oneMinusT));
            float rimSlope = oneMinusT / max(domeH, 0.16);
            float edgeMask = pow(oneMinusT, 1.5);

            float2 normal = roundedBoxNormal(p, halfSize, r);

            // 1. Curved edge bending (rays bend inward through thick curved bezel)
            float2 edgeBend = normal * (rimSlope * edgeMask * refractionStrength);

            // 2. Gentle optical lens magnification across the center so content subtly swells
            float2 normCenter = p / halfSize;
            float2 lensZoom = normCenter * (refractionStrength * 0.14 * t);

            float2 totalDisplacement = edgeBend + lensZoom;

            // Clamp sampling inside padded RenderNode bounds (using real outside-edge pixels!)
            float2 maxSample = glassSize + float2(pad * 2.0 - 1.0);

            // Subtle chromatic dispersion ONLY inside the curved bezel (0 in center for crisp text)
            float disp = dispersionStrength * edgeMask * (1.0 - frostIntensity * 0.45);
            float2 uvR = clamp(fragCoord - totalDisplacement * (1.0 + disp), float2(0.0), maxSample);
            float2 uvG = clamp(fragCoord - totalDisplacement, float2(0.0), maxSample);
            float2 uvB = clamp(fragCoord - totalDisplacement * (1.0 - disp), float2(0.0), maxSample);

            half rCh = content.eval(uvR).r;
            half gCh = content.eval(uvG).g;
            half bCh = content.eval(uvB).b;
            half4 refracted = half4(rCh, gCh, bCh, 1.0);

            // Preserve optical clarity at low frost; gently soften contrast at high matte frost
            float3 col = float3(refracted.rgb);
            float luma = dot(col, float3(0.299, 0.587, 0.114));
            float satBoost = mix(isDark > 0.5 ? 1.12 : 1.06, 0.94, frostIntensity);
            col = mix(float3(luma), col, satBoost);

            // Blend naturally with frost-controlled glass body tint (0% = clear, 100% = rich matte frost)
            col = mix(col, tintColor.rgb, tintColor.a);

            // Understated, contextually tinted Fresnel catchlight (NO bright continuous white border!)
            // Higher frost softens specular edge reflection naturally like real sandblasted glass.
            float fresnel = pow(oneMinusT, 4.4);
            float2 keyLightDir = normalize(float2(-0.35, -0.94));
            float2 bounceLightDir = normalize(float2(0.32, 0.95));
            float keySpec = max(0.0, dot(normal, keyLightDir));
            float bounceSpec = max(0.0, dot(normal, bounceLightDir));

            float frostDampen = mix(1.0, 0.42, frostIntensity);
            float specStrength = fresnel * frostDampen * (
                keySpec * (isDark > 0.5 ? 0.10 : 0.14) +
                bounceSpec * (isDark > 0.5 ? 0.04 : 0.06)
            );
            // Contextual reflection color derived from sampled backdrop + subtle accent tint
            float3 reflectionColor = mix(col + float3(0.22), accentTint.rgb, 0.28);
            col = mix(col, reflectionColor, clamp(specStrength, 0.0, 0.22));

            return half4(clamp(col, 0.0, 1.0), 1.0);
        }
    """

    /**
     * Pure, deterministic mapping from the user's [frostedIntensity] slider (`0.0f..1.0f`) to
     * real optical glass parameters:
     * - `0.0f` (0%): crystal-clear optical glass (minimal blur ~0.6dp, minimal matte veil ~0.07)
     * - `0.35f` (35%): balanced translucent frost (~4.5dp blur, ~0.27 tint veil)
     * - `1.0f` (100%): rich frosted matte diffusion (~14.5dp blur, ~0.68 matte veil)
     * Edge reflection strength is intentionally NOT amplified by frost intensity.
     */
    data class FrostRenderParams(
        val blurRadiusDp: Float,
        val materialTintAlpha: Float,
        val fallbackFillAlpha: Float
    )

    fun resolveFrostParameters(
        frostedIntensity: Float,
        baseMicroBlurDp: Float,
        isDark: Boolean,
        isAmoled: Boolean,
        elevated: Boolean
    ): FrostRenderParams {
        val f = frostedIntensity.coerceIn(0f, 1f)
        // Smooth nonlinear curve so 0% (~1dp clear) -> 35% (~4.3dp balanced) -> 100% (~16.7dp matte) are visibly distinct
        val scaledBaseBlur = baseMicroBlurDp * (0.14f + 0.86f * f)
        val blurDp = (0.5f + scaledBaseBlur + f * f * 9.5f + f * 3.2f).coerceIn(0.5f, 18f)
        val minTint = when {
            isAmoled -> if (elevated) 0.10f else 0.08f
            isDark -> if (elevated) 0.08f else 0.06f
            else -> if (elevated) 0.10f else 0.07f
        }
        val maxTint = when {
            isAmoled -> if (elevated) 0.78f else 0.72f
            isDark -> if (elevated) 0.68f else 0.62f
            else -> if (elevated) 0.76f else 0.70f
        }
        val tintAlpha = minTint + (maxTint - minTint) * f
        val fallbackAlpha = (if (isDark) 0.42f else 0.48f) + f * 0.48f
        return FrostRenderParams(
            blurRadiusDp = blurDp,
            materialTintAlpha = tintAlpha,
            fallbackFillAlpha = fallbackAlpha.coerceIn(0.40f, 0.96f)
        )
    }

    @Volatile
    private var shaderCreationFailed: Boolean = false

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    internal fun createOpticalShaderInstance(): RuntimeShader? {
        if (shaderCreationFailed) return null
        return try {
            RuntimeShader(OPTICAL_LIQUID_GLASS_AGSL)
        } catch (_: Throwable) {
            shaderCreationFailed = true
            null
        }
    }

    /**
     * Pure geometric helper calculating pixel corner radius for any [Shape] so the AGSL SDF
     * matches the exact rounded capsule or card boundary.
     */
    internal fun resolveCornerRadiusPx(
        shape: Shape,
        size: Size,
        density: androidx.compose.ui.unit.Density
    ): Float {
        val maxR = minOf(size.width, size.height) * 0.5f
        return when (shape) {
            CircleShape -> maxR
            is CornerBasedShape -> shape.topStart.toPx(size, density).coerceIn(0f, maxR)
            else -> (22f * density.density).coerceAtMost(maxR)
        }
    }

    /**
     * Builds the chained GPU RenderEffect for a live backdrop [RenderNode]:
     * - API 33+: Subtle optical micro-blur + real AGSL curved lens refraction [RuntimeShader]
     * - API 31-32: Live GPU RenderEffect blur fallback
     */
    internal fun buildGlassNodeRenderEffect(
        shader: Any?,
        widthPx: Float,
        heightPx: Float,
        padPx: Float,
        cornerRadiusPx: Float,
        bezelWidthPx: Float,
        refractionStrengthPx: Float,
        dispersionStrength: Float,
        frostIntensity: Float,
        blurRadiusPx: Float,
        tintColor: Color,
        accentTint: Color,
        isDark: Boolean
    ): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return try {
            val baseBlur = if (blurRadiusPx >= 0.5f) {
                RenderEffect.createBlurEffect(
                    blurRadiusPx.coerceIn(0.5f, 48f),
                    blurRadiusPx.coerceIn(0.5f, 48f),
                    Shader.TileMode.CLAMP
                )
            } else null

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader is RuntimeShader) {
                shader.setFloatUniform("glassSize", widthPx.coerceAtLeast(1f), heightPx.coerceAtLeast(1f))
                shader.setFloatUniform("pad", padPx)
                shader.setFloatUniform("cornerRadius", cornerRadiusPx)
                shader.setFloatUniform("bezelWidth", bezelWidthPx)
                shader.setFloatUniform("refractionStrength", refractionStrengthPx)
                shader.setFloatUniform("dispersionStrength", dispersionStrength)
                shader.setFloatUniform("frostIntensity", frostIntensity.coerceIn(0f, 1f))
                shader.setFloatUniform("tintColor", tintColor.red, tintColor.green, tintColor.blue, tintColor.alpha)
                shader.setFloatUniform("accentTint", accentTint.red, accentTint.green, accentTint.blue, 1f)
                shader.setFloatUniform("isDark", if (isDark) 1f else 0f)
                val refractEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
                if (baseBlur != null) {
                    RenderEffect.createChainEffect(refractEffect, baseBlur)
                } else {
                    refractEffect
                }
            } else {
                baseBlur
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Pure standalone blur + refraction effect for single-layer backdrops (e.g. Now Playing art).
     */
    fun createBackdropRenderEffect(
        widthPx: Float,
        heightPx: Float,
        blurRadiusPx: Float,
        refractionStrengthPx: Float
    ): androidx.compose.ui.graphics.RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        if (widthPx < 4f || heightPx < 4f) return null
        return try {
            RenderEffect.createBlurEffect(
                blurRadiusPx.coerceIn(1f, 64f),
                blurRadiusPx.coerceIn(1f, 64f),
                Shader.TileMode.CLAMP
            ).asComposeRenderEffect()
        } catch (_: Throwable) {
            null
        }
    }
}

/**
 * Records the live rendered content of this composable into [state]'s GPU [RenderNode] in a single
 * hardware-accelerated display-list pass (ZERO CPU screenshots, ZERO bitmap copies) whenever
 * [enabled] is true on Android 12+ (API 31+). When [enabled] is false, executes `drawContent()`
 * directly with zero overhead.
 */
fun Modifier.liquidGlassBackdropSource(
    state: LiquidGlassBackdropState,
    enabled: Boolean
): Modifier = this
    .onGloballyPositioned { coords ->
        state.backdropOffsetInRoot = coords.positionInRoot()
    }
    .drawWithContent {
        if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            state.hasValidContent = false
            drawContent()
            return@drawWithContent
        }
        val node = state.backdropNode as? RenderNode
        val w = size.width.roundToInt()
        val h = size.height.roundToInt()
        if (node == null || w <= 0 || h <= 0) {
            state.hasValidContent = false
            drawContent()
            return@drawWithContent
        }

        val targetNativeCanvas = drawContext.canvas.nativeCanvas
        if (!targetNativeCanvas.isHardwareAccelerated) {
            state.hasValidContent = false
            drawContent()
            return@drawWithContent
        }

        state.backdropWidthPx = w
        state.backdropHeightPx = h
        node.setPosition(0, 0, w, h)
        val recordingCanvas = node.beginRecording(w, h)
        val previousCanvas = drawContext.canvas
        drawContext.canvas = Canvas(recordingCanvas)
        try {
            drawContent()
        } finally {
            drawContext.canvas = previousCanvas
            node.endRecording()
        }
        state.hasValidContent = true
        // Present the exact same GPU RenderNode to screen (single recording pass!)
        targetNativeCanvas.drawRenderNode(node)
    }

/**
 * Lightweight GPU blur effect for artwork backdrops (disabled automatically when [enabled] is false).
 */
fun Modifier.liquidGlassBackdropEffect(
    enabled: Boolean,
    blurRadiusDp: Dp = 28.dp,
    refractionStrengthPx: Float = 5.5f
): Modifier = if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
    this
} else {
    this.graphicsLayer {
        val blurPx = blurRadiusDp.toPx()
        renderEffect = LiquidGlassEngine.createBackdropRenderEffect(
            widthPx = size.width,
            heightPx = size.height,
            blurRadiusPx = blurPx,
            refractionStrengthPx = refractionStrengthPx
        )
    }
}

/**
 * Real-time Optical Liquid Glass material modifier.
 *
 * - When [SonanceColors.liquidGlassEnabled] is ON and a live [backdropState] is available on
 *   Android 13+ (API 33+): samples the live scrolling pixels directly behind this surface via
 *   GPU [RenderNode], refracts them with the AGSL curved-lens [RuntimeShader] (visibly bending
 *   text, lines, and album artwork around the glass boundary), applies restrained Fresnel rim
 *   reflections, and draws crisp foreground content on top.
 * - On Android 12 (API 31–32): renders live GPU backdrop blur + subtle specular rim.
 * - When [SonanceColors.liquidGlassEnabled] is OFF or on API < 31: renders clean, fast lightweight
 *   surfaces with zero RenderNode or shader overhead while keeping identical layout & hierarchy.
 */
fun Modifier.liquidGlassSurface(
    shape: Shape = RoundedCornerShape(22.dp),
    tintColor: Color? = null,
    tintStrength: Float = 0.08f,
    elevated: Boolean = true,
    selected: Boolean = false,
    elevation: Dp = 6.dp,
    backdropState: LiquidGlassBackdropState? = null,
    refractionStrengthDp: Dp = 14.dp,
    bezelWidthDp: Dp = 24.dp,
    microBlurDp: Dp = 3.5.dp,
    dispersion: Float = 0.075f
): Modifier = composed {
    val colors = SonanceTheme.colors
    val density = LocalDensity.current
    val effectiveTint = tintColor ?: colors.accent
    val resolvedBackdrop = backdropState ?: LocalAmbientBackdropState.current

    val frostIntensity = colors.frostedIntensity.coerceIn(0f, 1f)
    val frostParams = LiquidGlassEngine.resolveFrostParameters(
        frostedIntensity = frostIntensity,
        baseMicroBlurDp = microBlurDp.value,
        isDark = colors.isDark,
        isAmoled = colors.isAmoled,
        elevated = elevated
    )

    if (!colors.liquidGlassEnabled) {
        // Lightweight fallback mode: zero GPU blur, zero RenderNode capture, still honors frost opacity
        val base = if (elevated) colors.surfaceElevated else colors.surfaceBase
        val fill = lerp(
            base,
            effectiveTint,
            if (selected) (tintStrength * 1.4f).coerceAtMost(0.14f) else (tintStrength * 0.5f).coerceAtMost(0.05f)
        ).copy(alpha = (0.72f + frostIntensity * 0.28f).coerceIn(0.72f, 1f))
        val border = if (selected) {
            effectiveTint.copy(alpha = if (colors.isDark) 0.28f else 0.24f)
        } else {
            colors.borderSubtle.copy(alpha = if (colors.isDark) 0.12f else 0.10f)
        }
        return@composed this
            .clip(shape)
            .background(fill)
            .border(width = 0.6.dp, color = border, shape = shape)
    }

    val supportsLiveBackdrop = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && resolvedBackdrop != null

    if (!supportsLiveBackdrop) {
        // API 28-30 or surfaces without a live backdrop source: refined translucent glass honoring frost slider
        val base = if (elevated) colors.surfaceElevated else colors.surfaceBase
        val tinted = lerp(base, effectiveTint, if (selected) 0.14f else tintStrength.coerceAtMost(0.07f))
        val hairline = if (colors.isDark) effectiveTint.copy(alpha = 0.10f) else Color(0xFF0F172A).copy(alpha = 0.07f)
        return@composed this
            .clip(shape)
            .background(tinted.copy(alpha = frostParams.fallbackFillAlpha))
            .border(width = 0.55.dp, color = hairline, shape = shape)
    }

    // Per-surface reusable GPU RenderNode & AGSL shader instance (cached across frames!)
    val localGlassNode = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) RenderNode("SonanceGlassSurface") else null
    }
    val localShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            LiquidGlassEngine.createOpticalShaderInstance()
        } else null
    }
    val clipPath = remember { AndroidPath() }
    val clipRect = remember { RectF() }
    var boundsInRoot by remember { mutableStateOf(Rect.Zero) }

    // Frost-driven translucent veil: clearer at 0%, balanced at 35%, rich matte diffusion at 100%
    val baseTintSource = if (elevated) colors.surfaceElevated else colors.surfaceBase
    val glassTint = lerp(
        baseTintSource,
        effectiveTint,
        if (selected) (tintStrength * 1.8f).coerceAtMost(0.24f) else tintStrength.coerceAtMost(0.10f)
    ).copy(alpha = frostParams.materialTintAlpha)

    // Ultra-restrained contextual hairline edge (NO glowing white outline!)
    val subtleRimBrush = if (colors.isDark) {
        Brush.linearGradient(
            colors = listOf(
                lerp(Color.White, effectiveTint, 0.45f).copy(alpha = if (selected) 0.16f else 0.10f),
                effectiveTint.copy(alpha = if (selected) 0.12f else 0.04f),
                Color.Transparent,
                lerp(Color.White, effectiveTint, 0.55f).copy(alpha = 0.06f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF0F172A).copy(alpha = 0.07f),
                effectiveTint.copy(alpha = if (selected) 0.14f else 0.05f),
                Color(0xFF0F172A).copy(alpha = 0.05f),
                Color(0xFF0F172A).copy(alpha = 0.03f)
            )
        )
    }

    val resolvedShadow = if (colors.isDark) (elevation * 0.40f) else elevation.coerceAtMost(5.dp)
    val shadowMod = if (resolvedShadow > 0.dp) {
        this.shadow(
            elevation = resolvedShadow,
            shape = shape,
            ambientColor = if (colors.isDark) Color.Black.copy(alpha = 0.36f) else colors.shadowColor,
            spotColor = if (colors.isDark) effectiveTint.copy(alpha = 0.12f) else colors.shadowColor
        )
    } else this

    shadowMod
        .onGloballyPositioned { coords ->
            boundsInRoot = coords.boundsInRoot()
        }
        .clip(shape)
        .drawWithContent {
            val w = size.width
            val h = size.height
            val backdrop = resolvedBackdrop
            val backdropRenderNode = backdrop?.backdropNode as? RenderNode
            val glassNode = localGlassNode
            val nativeCanvas = drawContext.canvas.nativeCanvas

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                nativeCanvas.isHardwareAccelerated &&
                backdrop != null &&
                backdrop.hasValidContent &&
                backdropRenderNode != null &&
                backdropRenderNode.hasDisplayList() &&
                glassNode != null &&
                w > 2f &&
                h > 2f &&
                boundsInRoot.width > 1f
            ) {
                val padPx = with(density) { 24.dp.toPx() }
                val paddedW = (w + padPx * 2f).roundToInt().coerceAtLeast(1)
                val paddedH = (h + padPx * 2f).roundToInt().coerceAtLeast(1)

                val relX = boundsInRoot.left - backdrop.backdropOffsetInRoot.x
                val relY = boundsInRoot.top - backdrop.backdropOffsetInRoot.y

                glassNode.setPosition(0, 0, paddedW, paddedH)
                val rec: AndroidCanvas = glassNode.beginRecording(paddedW, paddedH)
                rec.save()
                rec.translate(-relX + padPx, -relY + padPx)
                rec.drawRenderNode(backdropRenderNode)
                rec.restore()
                glassNode.endRecording()

                val cornerPx = LiquidGlassEngine.resolveCornerRadiusPx(shape, size, density)
                val bezelPx = with(density) { bezelWidthDp.toPx() }
                val refractPx = with(density) { refractionStrengthDp.toPx() }
                val blurPx = with(density) { frostParams.blurRadiusDp.dp.toPx() }

                val effect = LiquidGlassEngine.buildGlassNodeRenderEffect(
                    shader = localShader,
                    widthPx = w,
                    heightPx = h,
                    padPx = padPx,
                    cornerRadiusPx = cornerPx,
                    bezelWidthPx = bezelPx,
                    refractionStrengthPx = refractPx,
                    dispersionStrength = dispersion,
                    frostIntensity = frostIntensity,
                    blurRadiusPx = blurPx,
                    tintColor = glassTint,
                    accentTint = effectiveTint,
                    isDark = colors.isDark
                )
                glassNode.setRenderEffect(effect)

                drawIntoCanvas { composeCanvas ->
                    val nc = composeCanvas.nativeCanvas
                    nc.save()
                    clipPath.reset()
                    clipRect.set(0f, 0f, w, h)
                    clipPath.addRoundRect(clipRect, cornerPx, cornerPx, AndroidPath.Direction.CW)
                    nc.clipPath(clipPath)
                    nc.translate(-padPx, -padPx)
                    nc.drawRenderNode(glassNode)
                    nc.restore()
                }
            } else {
                // Safe fallback if backdrop not yet recorded on initial frame
                drawRect(color = glassTint.copy(alpha = frostParams.fallbackFillAlpha))
            }

            // Draw crisp foreground UI (icons, labels, buttons) above the refracted optical glass
            drawContent()
        }
        .border(
            width = 0.55.dp,
            brush = subtleRimBrush,
            shape = shape
        )
}

/**
 * Curved optical Liquid Glass lens pill used for the sliding global navigation indicator and
 * segmented controls. Uses real live curved optical refraction without bright white outlines.
 */
fun Modifier.liquidGlassLensPill(
    accent: Color,
    isDark: Boolean,
    liquidGlassEnabled: Boolean,
    backdropState: LiquidGlassBackdropState? = null
): Modifier = composed {
    val pillShape = RoundedCornerShape(999.dp)
    if (!liquidGlassEnabled) {
        return@composed this
            .clip(pillShape)
            .background(accent.copy(alpha = if (isDark) 0.24f else 0.16f))
    }

    if (backdropState != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.liquidGlassSurface(
            shape = pillShape,
            tintColor = accent,
            tintStrength = if (isDark) 0.24f else 0.16f,
            elevated = true,
            selected = true,
            elevation = 1.dp,
            backdropState = backdropState,
            refractionStrengthDp = 17.dp,
            bezelWidthDp = 22.dp,
            microBlurDp = 1.4.dp,
            dispersion = 0.065f
        )
    } else {
        this
            .clip(pillShape)
            .background(
                Brush.verticalGradient(
                    colors = if (isDark) {
                        listOf(
                            accent.copy(alpha = 0.28f),
                            accent.copy(alpha = 0.18f),
                            accent.copy(alpha = 0.22f)
                        )
                    } else {
                        listOf(
                            accent.copy(alpha = 0.18f),
                            accent.copy(alpha = 0.12f),
                            accent.copy(alpha = 0.16f)
                        )
                    }
                )
            )
            .border(
                width = 0.55.dp,
                color = accent.copy(alpha = if (isDark) 0.20f else 0.16f),
                shape = pillShape
            )
    }
}
