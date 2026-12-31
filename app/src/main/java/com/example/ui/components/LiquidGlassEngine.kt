package com.example.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * Real-time optical Liquid Glass engine ported natively to Android AGSL (API 33+)
 * from the WebGL2 physics equations of bilalgursen/liquid-glass (engine.ts & physics.ts):
 * - Analytic rounded-box SDF & dome height profile: sqrt(1 - (1 - t)^2)
 * - Inward curved-bevel optical refraction: -dir * refract * pow(edge, bendCurve)
 * - 3-channel RGB chromatic dispersion along the bevel refraction vector
 * - Center lens magnification & vibrancy boost
 * - Studio top reflection, inner bevel depth shading, and Fresnel rim glow
 * - Glisse diagonal upper-left key highlight + lower-right specular echo
 * - Warm internal bottom caustic + interactive finger-press radial light burst
 *
 * Zero third-party libraries, zero CPU bitmap readbacks, 100% GPU hardware-accelerated.
 */
object LiquidGlassShaders {

    const val LIQUID_GLASS_AGSL: String = """
uniform shader content;
uniform float2 uResolution;
uniform float uDensity;
uniform float uCornerRadius;
uniform float uBevel;
uniform float uRefract;
uniform float uDispersion;
uniform float uMagnify;
uniform float uSaturation;
uniform float uRimIntensity;
uniform float uCaustic;
uniform float uInnerShading;
uniform float uPress;
uniform float2 uTouchPos;
uniform float4 uTint;

float sdRoundRect(float2 p, float2 halfSize, float radius) {
    float r = min(radius, min(halfSize.x, halfSize.y));
    float2 q = abs(p) - halfSize + r;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

float domeHeight(float dist, float bevel) {
    float t = pow(clamp(-dist / max(bevel, 1.0), 0.0001, 1.0), 1.0 / 1.4);
    return sqrt(max(1.0 - (1.0 - t) * (1.0 - t), 0.0));
}

float3 sampleClamped(float2 pos) {
    float2 safe = clamp(pos, float2(1.0), max(uResolution - float2(1.0), float2(1.0)));
    return float3(content.eval(safe).rgb);
}

float3 srgbDim(float3 k) {
    return pow(clamp(k, float3(0.0001), float3(1.0)), float3(1.0 / 2.2));
}

half4 main(float2 fragCoord) {
    float2 halfSize = uResolution * 0.5;
    float2 local = fragCoord - halfSize;
    float r = min(uCornerRadius, min(halfSize.x, halfSize.y));
    float dist = sdRoundRect(local, halfSize, r);

    // Analytic finite-difference outward SDF normal
    float eps = 1.0;
    float dx = sdRoundRect(local + float2(eps, 0.0), halfSize, r) - sdRoundRect(local - float2(eps, 0.0), halfSize, r);
    float dy = sdRoundRect(local + float2(0.0, eps), halfSize, r) - sdRoundRect(local - float2(0.0, eps), halfSize, r);
    float2 dir = normalize(float2(dx, dy) + float2(1e-5, 0.0));

    float bevel = max(min(uBevel, min(halfSize.x, halfSize.y)), 2.0);
    float h = domeHeight(dist, bevel);
    float normalZ = clamp(h, 0.0, 1.0);
    float edge = 1.0 - smoothstep(0.0, bevel, -dist);
    float pressBoost = clamp(uPress, 0.0, 1.15);

    // Optical refraction: magnify center gently, bend inward strongly along curved bevel
    float refractPx = uRefract * (1.0 + 0.55 * pressBoost);
    float mag = uMagnify * (1.0 + 0.75 * pressBoost);
    float2 magnified = local / (1.0 + mag * h);
    float2 bend = -dir * refractPx * pow(max(edge, 1e-4), 2.15);

    // 3-channel RGB chromatic dispersion along the refraction vector (engine.ts bent())
    float split = uDispersion * (0.45 + 0.55 * edge) * (1.0 + 0.4 * pressBoost);
    float2 basePos = halfSize + magnified;
    float3 glass = float3(
        sampleClamped(basePos + bend * (1.0 + split)).r,
        sampleClamped(basePos + bend).g,
        sampleClamped(basePos + bend * (1.0 - split)).b
    );

    // Vibrancy boost so wallpaper photography stays vivid through glass
    float luma = dot(glass, float3(0.2126, 0.7152, 0.0722));
    glass = max(mix(float3(luma), glass, uSaturation), float3(0.0));

    // Subtle atmospheric tint from current wallpaper (harmonizes chrome without greying out)
    glass = mix(glass, uTint.rgb, clamp(uTint.a, 0.0, 0.65));

    // Top studio reflection & subtle inner bevel shading (engine.ts lines 2170 & 2225)
    float ny = local.y / max(halfSize.y, 1.0);
    float nx = local.x / max(halfSize.x, 1.0);
    float topGrad = (1.0 - smoothstep(-0.05, 0.75, ny)) * (1.0 - nx * 0.10) * 0.14;
    glass += float3(0.95, 0.97, 1.0) * topGrad * (1.0 - 0.35 * edge);

    float up = clamp(-dir.y, 0.0, 1.0);
    float down = clamp(dir.y, 0.0, 1.0);
    float left = clamp(-dir.x, 0.0, 1.0);
    float right = clamp(dir.x, 0.0, 1.0);

    float innerBand = smoothstep(-bevel * 0.22, -bevel * 0.025, dist);
    glass *= srgbDim(float3(1.0) - float3(innerBand * (up * 0.65 + left * 0.45 + right * 0.25 + down * 0.15) * uInnerShading * 1.4));

    float hx = (dist + bevel * 0.45) / max(bevel * 0.28, 1.0);
    float ring = exp(-hx * hx);
    glass *= srgbDim(float3(1.0) - float3(ring * (right * 0.6 + up * 0.4 + left * 0.35 + down * 0.25) * uInnerShading));

    // Fresnel rim glow + studio rim highlight (density-scaled for 320–560dpi consistency)
    float pxScale = max(uDensity, 1.0);
    float fresnel = pow(max(1.0 - normalZ, 1e-4), 5.0);
    float rimWidth = 1.35 * pxScale;
    float rimLine = 1.0 - smoothstep(0.0, rimWidth * 1.6, abs(dist + rimWidth * 0.9));
    float rimDir = up * up * 0.85 + left * left * 0.65 + right * right * 0.45 + down * down * 0.35;
    glass += float3(1.0) * (rimLine * rimDir * uRimIntensity + fresnel * 0.22 * uRimIntensity);

    // Glisse diagonal bezel shine: bright upper-left key arc + subtle lower-right echo (engine.ts line 2331)
    float toLight = abs(dir.x + dir.y);
    float shineDepth = max(-dist, 0.0) / (1.35 * pxScale * sqrt(max(1.0, toLight)));
    if (shineDepth < 1.0 && toLight > 0.01) {
        float bevelShine = 0.56 * pow(clamp(toLight, 1e-4, 1.0), 1.45) * (1.0 - pow(max(shineDepth, 1e-4), 1.5));
        glass = mix(glass, float3(1.0), clamp(bevelShine, 0.0, 0.76));
    }

    // Warm internal bottom caustic (engine.ts line 2320)
    float depthFrac = clamp(-dist / max(bevel, 1.0), 0.0, 1.0);
    float causticBand = smoothstep(0.10, 0.55, 1.0 - depthFrac) * smoothstep(0.0, 0.16, depthFrac);
    glass += float3(1.0, 0.93, 0.86) * causticBand * down * uCaustic;

    // Interactive touch-press radial light burst
    if (pressBoost > 0.005) {
        float touchRadius = max(min(uResolution.x, uResolution.y) * 1.1, 40.0);
        float dTouch = length(fragCoord - uTouchPos);
        float spot = max(1.0 - dTouch / touchRadius, 0.0);
        glass = mix(glass, float3(1.0), clamp(spot * spot * 0.24 * pressBoost, 0.0, 0.35));
    }

    return half4(half3(clamp(glass, float3(0.0), float3(1.0))), half(1.0));
}
"""
}

/**
 * Shared live backdrop state holding a single GPU GraphicsLayer of the full-screen wallpaper.
 */
@Stable
class LiquidGlassBackdropState(
    val layer: GraphicsLayer,
) {
    var rootOrigin by mutableStateOf(Offset.Zero)
        internal set
    var isReady by mutableStateOf(false)
        internal set
    var version by mutableIntStateOf(0)
        internal set

    fun invalidate() {
        version++
    }
}

@Composable
fun rememberLiquidGlassBackdropState(): LiquidGlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiquidGlassBackdropState(layer) }
}

/**
 * Captures the full-screen wallpaper canvas into [state]'s GPU GraphicsLayer on every draw pass
 * with zero CPU readback. Place on the wallpaper container (never wrapping the glass overlays).
 */
fun Modifier.liquidGlassBackdrop(
    state: LiquidGlassBackdropState,
    enabled: Boolean,
): Modifier = if (!enabled) {
    this
} else {
    this
        .onGloballyPositioned { coords ->
            state.rootOrigin = coords.positionInRoot()
        }
        .drawWithContent {
            if (size.width > 0f && size.height > 0f) {
                state.layer.record {
                    this@drawWithContent.drawContent()
                }
                state.isReady = true
                drawLayer(state.layer)
            } else {
                drawContent()
            }
        }
}

/**
 * Renders a live-refracting Liquid Glass lens directly over [backdropState] on Android 13+ (AGSL),
 * with automatic graceful fallback to blur (API 31-32) or specular glass (API 24-30 / toggle off).
 */
@Composable
fun LiquidGlassLens(
    backdropState: LiquidGlassBackdropState?,
    enabled: Boolean,
    shape: Shape,
    cornerRadius: Dp,
    tintColor: Color,
    tintAlpha: Float,
    modifier: Modifier = Modifier,
    frostBlur: Dp = 5.dp,
    refractStrength: Dp = 14.dp,
    bevelWidth: Dp = 18.dp,
    dispersion: Float = 0.22f,
    magnify: Float = 0.045f,
    pressProgress: Float = 0f,
    touchOffset: Offset = Offset.Zero,
    invalidationReader: () -> Unit = {},
    fallbackBackground: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    var lensOrigin by remember { mutableStateOf(Offset.Zero) }
    var lensSize by remember { mutableStateOf(IntSize.Zero) }

    val canUseAgsl = enabled && backdropState != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val canUseBlurFallback = enabled && backdropState != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

    val agslShader = if (canUseAgsl) {
        remember {
            createLiquidGlassShaderOrNull()
        }
    } else {
        null
    }

    Box(
        modifier = modifier.onGloballyPositioned { coords ->
            lensOrigin = coords.positionInRoot()
            lensSize = coords.size
        },
    ) {
        if (canUseAgsl && agslShader != null && backdropState != null && backdropState.isReady &&
            lensSize.width > 0 && lensSize.height > 0
        ) {
            val w = lensSize.width.toFloat()
            val h = lensSize.height.toFloat()
            val cornerPx = with(density) { cornerRadius.toPx() }
            val blurPx = with(density) { frostBlur.toPx() }
            val refractPx = with(density) { refractStrength.toPx() }
            val bevelPx = with(density) { bevelWidth.toPx() }
            val resolvedTouch = if (touchOffset == Offset.Zero) Offset(w * 0.5f, h * 0.5f) else touchOffset

            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        clip = true
                        this.shape = shape
                        renderEffect = buildAgslLiquidGlassRenderEffect(
                            shader = agslShader,
                            width = w,
                            height = h,
                            density = density.density,
                            cornerRadiusPx = cornerPx,
                            bevelPx = bevelPx,
                            refractPx = refractPx,
                            dispersion = dispersion,
                            magnify = magnify,
                            blurPx = blurPx,
                            press = pressProgress,
                            touchPos = resolvedTouch,
                            tint = tintColor,
                            tintAlpha = tintAlpha,
                        )?.asComposeRenderEffect()
                    }
                    .drawBehind {
                        // Draw-phase subscription: re-samples live pixels at 120Hz during pager swipe with zero recomposition
                        invalidationReader()
                        @Suppress("UNUSED_EXPRESSION")
                        backdropState.version
                        val dx = backdropState.rootOrigin.x - lensOrigin.x
                        val dy = backdropState.rootOrigin.y - lensOrigin.y
                        translate(left = dx, top = dy) {
                            drawLayer(backdropState.layer)
                        }
                    },
            )
        } else if (canUseBlurFallback && backdropState != null && backdropState.isReady &&
            lensSize.width > 0 && lensSize.height > 0
        ) {
            val blurPx = with(density) { (frostBlur * 1.4f).toPx() }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        clip = true
                        this.shape = shape
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurPx > 0.5f) {
                            renderEffect = RenderEffect.createBlurEffect(
                                blurPx,
                                blurPx,
                                Shader.TileMode.CLAMP,
                            ).asComposeRenderEffect()
                        }
                    }
                    .drawBehind {
                        invalidationReader()
                        @Suppress("UNUSED_EXPRESSION")
                        backdropState.version
                        val dx = backdropState.rootOrigin.x - lensOrigin.x
                        val dy = backdropState.rootOrigin.y - lensOrigin.y
                        translate(left = dx, top = dy) {
                            drawLayer(backdropState.layer)
                        }
                    },
            )
            fallbackBackground()
        } else {
            fallbackBackground()
        }

        content()
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createLiquidGlassShaderOrNull(): RuntimeShader? = runCatching {
    RuntimeShader(LiquidGlassShaders.LIQUID_GLASS_AGSL)
}.getOrNull()

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun buildAgslLiquidGlassRenderEffect(
    shader: RuntimeShader,
    width: Float,
    height: Float,
    density: Float,
    cornerRadiusPx: Float,
    bevelPx: Float,
    refractPx: Float,
    dispersion: Float,
    magnify: Float,
    blurPx: Float,
    press: Float,
    touchPos: Offset,
    tint: Color,
    tintAlpha: Float,
): RenderEffect? = runCatching {
    shader.setFloatUniform("uResolution", width, height)
    shader.setFloatUniform("uDensity", density)
    shader.setFloatUniform("uCornerRadius", cornerRadiusPx)
    shader.setFloatUniform("uBevel", bevelPx)
    shader.setFloatUniform("uRefract", refractPx)
    shader.setFloatUniform("uDispersion", dispersion)
    shader.setFloatUniform("uMagnify", magnify)
    shader.setFloatUniform("uSaturation", 1.24f)
    shader.setFloatUniform("uRimIntensity", 0.58f)
    shader.setFloatUniform("uCaustic", 0.14f)
    shader.setFloatUniform("uInnerShading", 0.10f)
    shader.setFloatUniform("uPress", press)
    shader.setFloatUniform("uTouchPos", touchPos.x, touchPos.y)
    shader.setFloatUniform("uTint", tint.red, tint.green, tint.blue, tintAlpha)

    val refractEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
    if (blurPx > 0.5f) {
        val blurEffect = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
        RenderEffect.createChainEffect(refractEffect, blurEffect)
    } else {
        refractEffect
    }
}.getOrNull()
