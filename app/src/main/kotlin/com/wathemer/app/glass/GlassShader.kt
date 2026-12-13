package com.wathemer.app.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import kotlin.math.sqrt

/** The glass programs, assembled from shared fragments: panes split refraction and light around their blur, bubbles fuse both, plus a rim, a cap for flat stamps and iOS style's own. */
object GlassShader {

    private const val TAG = "WaThemer.Shader"

    /** Shared prelude (SDF, gradient, lens profile), included in every program so geometry cannot drift. */
    private val COMMON = """
        uniform float2 size;
        uniform float4 radii;        // per-corner radius, TL TR BR BL; four equal values are the old single radius
        uniform float  bevel;        // band width, px
        uniform float  depth;        // glass thickness, px
        uniform float  cornerSmooth;
        /**
         * How far the surface continues past the drawn area, per side (l, t, r, b).
         *
         * For a surface whose edge is off-screen (a full-width band under the status bar), an SDF
         * edge at the view boundary paints a bright bevel rim along the top of the display, which is
         * exactly the seam such a band exists to avoid. Expanding the SDF's extents past the view
         * puts that edge where nobody can see it and leaves the visible region on the flat plateau.
         */
        uniform float4 expand;
        /**
         * Top fade: `x` = where the ramp starts in surface-local px (may be negative, i.e. above the
         * surface), `y` = its length. 0 length disables. Positioned in screen space rather than at the
         * surface's own edge, because it dissolves a surface travelling up past a fixed line.
         */
        uniform float2 fadeTop;

        /**
         * Polynomial smooth-max, to kill an artefact rather than for elegance.
         *
         * A rounded-rect SDF's interior is `max(q.x, q.y)`, whose gradient flips discontinuously
         * across the diagonal where q.x == q.y. Those diagonals run inward from each corner and any
         * normal derived from the gradient inherits the jump, so a wide bevel paints two hard
         * 45-degree seams in from every corner and the surface reads as a trapezium.
         */
        float smaxp(float a, float b, float k) {
            float h = clamp(0.5 + 0.5 * (a - b) / k, 0.0, 1.0);
            return mix(b, a, h) + k * h * (1.0 - h);
        }

        // Inigo Quilez rounded box. Negative inside, zero on the edge.
        float sdRoundRect(float2 p, float2 halfSize, float r, float k) {
            float2 q = abs(p) - halfSize + r;
            return length(max(q, 0.0)) + min(smaxp(q.x, q.y, k), 0.0) - r;
        }

        /**
         * Quarter-circle lens cross-section. Returns (height, slope).
         *
         * t is 0 at the rim and 1 at `bevel` inside. Near-flat in the interior, vertical at
         * the very edge, which is where a real lens does all its bending.
         */
        float2 lensProfile(float t) {
            if (t <= 0.0) return float2(0.0, 8.0);
            if (t >= 1.0) return float2(1.0, 0.0);
            float u = 1.0 - t;
            float h = sqrt(max(1.0 - u * u, 1e-6));
            return float2(h, min(u / max(h, 1e-3), 8.0));
        }

        /**
         * Everything both programs need about the surface at one point, in one float4: `xy` is the
         * normal's xy, `z` is t (0 at the rim, 1 at the flat interior), `w` the signed distance.
         *
         * The normal's z is recoverable: unit length, and positive because the surface faces the
         * viewer. Packing it this way avoids an out parameter. AGSL is a restricted dialect
         * and anything it rejects fails at runtime compile, taking refraction and lighting with it.
         */
        float4 surfaceAt(float2 fragCoord) {
            // The SDF works in the expanded surface, not the drawn one; see expand. With all four
            // sides expanded the whole visible area is interior, so there is no bevel and no rim.
            float2 halfSize = (size + float2(expand.x + expand.z, expand.y + expand.w)) * 0.5;
            float2 p = (fragCoord + float2(expand.x, expand.y)) - halfSize;
            float k = max(cornerSmooth, 0.5);
            // Quadrant-selected radius. Safe: the SDF's value on a straight edge is radius-independent,
            // so the switch lines at the axis midpoints cannot seam; only the corners differ.
            float r = (p.x < 0.0) ? ((p.y < 0.0) ? radii.x : radii.w)
                                  : ((p.y < 0.0) ? radii.y : radii.z);
            float d = sdRoundRect(p, halfSize, r, k);
            float t = clamp(-d / max(bevel, 1.0), 0.0, 1.0);
            // On the plateau the normal is +z whatever the gradient says, so the gradient's four taps are skipped.
            if (t >= 1.0) return float4(0.0, 0.0, 1.0, d);

            float2 g = float2(
                sdRoundRect(p + float2(1.0, 0.0), halfSize, r, k) -
                sdRoundRect(p - float2(1.0, 0.0), halfSize, r, k),
                sdRoundRect(p + float2(0.0, 1.0), halfSize, r, k) -
                sdRoundRect(p - float2(0.0, 1.0), halfSize, r, k)
            );
            float gl = length(g);
            float2 n2 = gl > 0.0001 ? g / gl : float2(0.0, -1.0);

            float2 hp = lensProfile(t);
            float s = (depth / max(bevel, 1.0)) * hp.y;
            float3 n = normalize(float3(n2 * s, 1.0));
            return float4(n.xy, t, d);
        }

        /** Recover the normal's z. Unit length, and positive because it faces the viewer. */
        float normalZ(float2 nxy) { return sqrt(max(1.0 - dot(nxy, nxy), 0.0)); }

        /**
         * Coverage multiplier for the fade. One definition for both programs, because the
         * transmitted image and the lighting must vanish over the same pixels or the tint outlives
         * the backdrop and the surface ends in a pale ghost of itself.
         */
        float fadeAt(float2 fragCoord) {
            float f = 1.0;
            // Linear here, deliberately. AbsListView's fading edge is a linear gradient, and it is
            // dissolving the text of the same bubbles this dissolves the glass of; a squared ramp
            // would visibly separate the two as a row travels up.
            if (fadeTop.y > 0.0) {
                f *= clamp((fragCoord.y - fadeTop.x) / fadeTop.y, 0.0, 1.0);
            }
            return f;
        }
    """.trimIndent()

    /** The transmission's uniforms, one text for the pane, rim and bubble programs. */
    private val REFRACT_UNIFORMS = """
        uniform shader content;
        uniform float ior;
        uniform float dispersion;
        uniform float magnify;
        uniform float maxDisplace;    // px, soft ceiling on the bend
        uniform float transGamma;     // <1 lifts the transmitted darks; 1 is off
        uniform float saturation;     // colour put back after the blur; 1 is off
        uniform float bloom;          // lift of what is already bright; 0 is off
        uniform float bloomThreshold; // level the lift starts above, in the grade's space; set from the dim so it stays reachable
        uniform float dim;            // the wallpaper dim, applied before the gamma; 0 when the capture or copy already carries it
        uniform float capKnee;        // where the brightness cap starts easing, in the grade's space
        uniform float capCeil;        // the brightness it eases toward; 0 is off
    """.trimIndent()

    /** The light pass's uniforms, one text for the pane and the bubble programs. */
    private val LIGHT_UNIFORMS = """
        uniform float4 tint;             // straight (non-premultiplied) rgba
        uniform float  specStrength;
        uniform float  specPower;
        uniform float  specPower2;
        uniform float2 light1;
        uniform float2 light2;
        uniform float  fresnelStrength;
        uniform float  fresnelPower;
        uniform float  microAmp;         // normal-tilt noise amplitude; 0 disables
        uniform float  microScale;       // noise period, px
        uniform float  innerShadow;      // dark band just inside the rim; 0 disables
        uniform float  sheenStrength;    // broad third lobe; 0 disables
        uniform float  sheenPower;
        uniform float2 light3;
        uniform float2 pressPos;         // surface-local px; a press pools light here
        uniform float  pressAmp;         // added to the light scalar; 0 disables
        uniform float  pressR;           // pool radius, px
        uniform float  edgeShadow;       // darkening on the outer edge; 0 disables
    """.trimIndent()

    /** Snell through the slab to the displacement `off`; needs `n` and `fragCoord` in scope. */
    private val TRANSMIT_BEND = """
            // Snell, then walk the bent ray down through the slab to the backdrop plane. On the
            // flat plateau n = +z, the ray comes straight back out and the displacement is exactly
            // zero, so the readable middle falls out of the maths rather than being a special case.
            float eta  = 1.0 / max(ior, 1.0001);
            float cosi = n.z;
            float kk   = 1.0 - eta * eta * (1.0 - cosi * cosi);
            float2 off = float2(0.0);
            if (kk > 0.0) {
                float  f   = eta * cosi - sqrt(kk);
                float2 txy = f * n.xy;                       // f < 0 for a convex bevel: inward
                float  tz  = -eta + f * n.z;
                off = txy * (depth / max(-tz, 1e-4));
            }

            // A soft ceiling, not a clamp. Displacement grows with thickness, which tracks the
            // band, which tracks the surface size, so on a large panel the physical answer is a
            // smear rather than a lens, 241 px on the chat-list card. A hard clamp would flatten a
            // wide region to one value and draw a visible ring; this asymptotes toward the limit,
            // so the profile's shape survives and only its amplitude is bounded.
            float len = length(off);
            if (len > 0.0) off *= maxDisplace / (maxDisplace + len);

            // Optional whole-surface magnification: contract the sampled coordinate toward the
            // centre, tapering off near the rim so it does not fight the lensing there.
            if (magnify > 0.0) {
                float2 halfSize = max(size * 0.5, float2(1.0));
                float2 nd = (fragCoord - size * 0.5) / halfSize;
                off -= nd * halfSize * magnify * (1.0 - clamp(dot(nd, nd), 0.0, 1.0));
            }
    """.trimIndent()

    /** The pane's three reads into `outc`; the fringe always runs because the panes keep dispersion on. */
    private val TAPS_PANE = """
            // Per-channel spread, gated by edge weight so the fringe only exists at the rim.
            float  w  = 1.0 - t;
            float2 dR = off * (1.0 - dispersion * w);
            float2 dB = off * (1.0 + dispersion * w);

            float2 lo = float2(0.5, 0.5);
            float2 hi = size - float2(0.5, 0.5);
            half4 cg = content.eval(clamp(fragCoord + off, lo, hi));
            half  cr = content.eval(clamp(fragCoord + dR,  lo, hi)).r;
            half  cb = content.eval(clamp(fragCoord + dB,  lo, hi)).b;
            half4 outc = half4(cr, cg.g, cb, cg.a);
    """.trimIndent()

    /** The bubble's reads into `outc`, reused by the rim program; the fringe reads are skipped when dispersion is 0. */
    private val TAPS_BUBBLE = """
            float2 lo = float2(0.5, 0.5);
            float2 hi = size - float2(0.5, 0.5);
            half4 cg = content.eval(clamp(fragCoord + off, lo, hi));
            half  cr = cg.r;
            half  cb = cg.b;
            // Uniform branch, so it costs nothing; a bubble with dispersion 0 pays one read, not three.
            if (dispersion > 0.0) {
                float  w  = 1.0 - t;
                float2 dR = off * (1.0 - dispersion * w);
                float2 dB = off * (1.0 + dispersion * w);
                cr = content.eval(clamp(fragCoord + dR, lo, hi)).r;
                cb = content.eval(clamp(fragCoord + dB, lo, hi)).b;
            }
            half4 outc = half4(cr, cg.g, cb, cg.a);
    """.trimIndent()

    /** The sharp wallpaper bent in the band and crossfaded over the copy before the grade; the plateau keeps the copy. */
    private val TAPS_SHARP = """
            if (detail > 0.0 && t < 0.999) {
                float u = 1.0 - t;
                half4 sh = sharp.eval(clamp(fragCoord + off, lo, hi));
                sh = half4(sh.rgb * half(1.0 - sharpDim), sh.a);
                outc = mix(outc, sh, half(detail * u * u));
            }
    """.trimIndent()

    /** The wallpaper dim in float and before the gamma: the same multiply the capture did in eight bits, without the lost codes. */
    private val TRANSMIT_DIM = """
            if (dim > 0.0) outc = half4(outc.rgb * half(1.0 - dim), outc.a);
    """.trimIndent()

    /** Transmission gamma on `outc`, before any coverage multiply or the premultiplication breaks. */
    private val TRANSMIT_GAMMA = """
            // Transmission gamma, which is what stops the backdrop reading as frosted. See
            // GlassParams.transGamma for the measurements behind the default.
            //
            // Applied only where the capture is opaque. These are premultiplied colours, so `pow`
            // on the rgb of a partially transparent pixel would break the premultiplication and
            // fringe the edge; the underlay covers the whole screen, so a > 0.99 holds wherever it
            // matters. half3(...) is spelled out because a half4 built from a float3 and a half is
            // a combination AGSL need not accept, and an AGSL error is a runtime compile failure
            // that takes the whole program with it.
            if (transGamma < 0.999 && outc.a > 0.99) {
                outc = half4(half3(pow(float3(outc.rgb), float3(transGamma))), outc.a);
            }
    """.trimIndent()

    /** Colour and glow into the transmission, about luma in the squared display value; the transfer pair is the cheap square, not the exact curve. */
    private val TRANSMIT_GRADE = """
            // Opaque pixels only, like the gamma: a partially covered premultiplied pixel would break its premultiplication.
            if ((abs(saturation - 1.0) > 0.001 || bloom > 0.0) && outc.a > 0.99) {
                float3 lin = float3(outc.rgb) * float3(outc.rgb);
                float  l   = dot(lin, float3(0.2126, 0.7152, 0.0722));
                lin = mix(float3(l), lin, saturation);
                // A soft threshold: only what is already bright glows, the rest is untouched.
                if (bloom > 0.0) lin += bloom * max(lin - float3(bloomThreshold), float3(0.0));
                // Clamped to the alpha's square, so the root stays under the alpha and the pixel stays premultiplied.
                float aa = float(outc.a) * float(outc.a);
                lin = clamp(lin, float3(0.0), float3(aa));
                outc = half4(half3(sqrt(lin)), outc.a);
            }
    """.trimIndent()

    /** Bright backdrop eased toward a ceiling in the grade's squared space; under the knee nothing moves, so dark backdrops keep their look. */
    private val TRANSMIT_CAP = """
            // Opaque pixels only, like the grade; the scale only lowers, so the pixel stays premultiplied.
            if (capCeil > 0.0 && outc.a > 0.99) {
                float3 capLin = float3(outc.rgb) * float3(outc.rgb);
                float  capL   = dot(capLin, float3(0.2126, 0.7152, 0.0722));
                if (capL > capKnee) {
                    float capSpan = max(capCeil - capKnee, 0.001);
                    float capTo   = capKnee + capSpan * (1.0 - exp(-(capL - capKnee) / capSpan));
                    outc = half4(half3(sqrt(capLin * (capTo / capL))), outc.a);
                }
            }
    """.trimIndent()

    /** Hash and value noise for the micro-distortion window. */
    private val NOISE_FNS = """
        /**
         * Hash and value noise for the micro-distortion window. Written out rather than looped,
         * because AGSL only accepts compile-time unrollable loops, and kept in the light program
         * alone so the transmission carries no dead code.
         *
         * Dave Hoskins' "hash without sine" hash12, chosen for precision rather than taste: every
         * intermediate stays small, `fract` first so values are in [0,1), then a dot product
         * reaching at most ~35. Sine-based hashes and the common
         * `fract(p * 123.34; dot(q, q + 45.32); fract(q.x * q.y))` form both push an intermediate to
         * ~8300 before the final `fract`, which is fine in fp32 and keeps almost no fractional bits
         * in mediump. A hash that collapses toward a few values does not look broken, it looks like
         * flat or blocky glass, and this has to run on hardware we do not have.
         */
        float hash21(float2 p) {
            float3 q = fract(float3(p.x, p.y, p.x) * 0.1031);
            q += dot(q, q.yzx + 33.33);
            return fract((q.x + q.y) * q.z);
        }

        float vnoise(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);   // smoothstep, so the field is continuous
            float a = hash21(i);
            float b = hash21(i + float2(1.0, 0.0));
            float c = hash21(i + float2(0.0, 1.0));
            float d = hash21(i + float2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }
    """.trimIndent()

    /** Micro distortion of `nxy`; needs `sf`, `nxy`, `fragCoord` in scope. */
    private val MICRO_STEPS = """
            // Micro distortion, windowed to zero at both ends of the band.
            //
            // At t == 1 it is correctness: GlassView draws this program only over the bevel band and
            // fills the interior with flatInteriorColor(), a CPU-computed constant for the t == 1
            // case, so anything surviving to t == 1 disagrees with that constant and steps the
            // band's inner edge.
            //
            // At t == 0 it is appearance: noise that peaks at the rim tilts the one crisp feature
            // the effect depends on, the hairline highlight, and the outline reads speckled.
            //
            // 4t(1-t) peaks at t = 0.5 and falls to 0 at both ends. The specular arcs sit at
            // t ~= 0.65 for the shipped light directions, where |n.xy| matches the half-vector's
            // 0.349 tilt, so they still get texture while the outline stays clean.
            //
            // Two uncorrelated samples for the two axes rather than a gradient of one: a tilt field
            // need not be curl-free, and this halves the noise evaluations.
            if (microAmp > 0.0) {
                float tt = clamp(sf.z, 0.0, 1.0);
                float w = 4.0 * tt * (1.0 - tt);
                if (w > 0.0) {
                    float2 q = fragCoord / max(microScale, 1.0);
                    float2 j = float2(vnoise(q), vnoise(q + float2(37.7, 11.3))) - 0.5;
                    nxy += j * (2.0 * microAmp * w);
                }
            }
    """.trimIndent()

    /** Lighting from `n` and `sf` into premultiplied `rgb` and `a`; the caller applies coverage. */
    private val LIGHT_STEPS = """
            // Suppress the highlight on the flat interior. n.z is 1 there, so `rim` is 0.
            //
            // Squared, not `min(rim * 6, 1)` as the reference has it. That form saturates as soon
            // as the surface tilts at all, which suits a narrow band but not one a quarter of the
            // surface's smaller dimension: it held the mask at full strength across most of the
            // band, and the lobe stopped being an arc and became a dome over every rounded cap.
            float rim = 1.0 - n.z * n.z;
            float rimMask = rim * rim;

            float3 V = float3(0.0, 0.0, 1.0);
            float3 H1 = normalize(normalize(float3(light1, 1.0)) + V);
            float3 H2 = normalize(normalize(float3(light2, 1.0)) + V);
            float spec = (pow(max(dot(n, H1), 0.0), specPower) +
                          pow(max(dot(n, H2), 0.0), specPower2) * 0.45) * specStrength * rimMask;

            // A deliberately broad third lobe. specPower 96 and specPower2 44 both draw thin arcs;
            // a low exponent spreads a wide wash along the same band, and the two together read as
            // a lit surface rather than as one drawn highlight. Multiplied by rimMask like the
            // others, so it cannot disturb flatInteriorColor() on the plateau.
            if (sheenStrength > 0.0) {
                float3 H3 = normalize(normalize(float3(light3, 1.0)) + V);
                spec += pow(max(dot(n, H3), 0.0), sheenPower) * sheenStrength * rimMask;
            }

            // Fresnel stays, demoted: a weak whitening around the whole perimeter rather than
            // the entire lighting model.
            float f0 = 0.04;
            float fres = (f0 + (1.0 - f0) * pow(1.0 - n.z, fresnelPower)) * fresnelStrength;

            float light = clamp(spec + fres, 0.0, 1.0);

            // Press pool, ADDED TO THE SCALAR: a normal bump hits the pow(1-n.z,5) rim as microAmp did.
            if (pressAmp > 0.0) {
                float pw = 1.0 - clamp(length(fragCoord - pressPos) / max(pressR, 1.0), 0.0, 1.0);
                light = clamp(light + pressAmp * pw * pw, 0.0, 1.0);
            }

            // A soft dark band just inside the bright rim, peaking at t = 0.35 and gone by 0.75, so
            // it too vanishes before the plateau. At a real glass edge the specular line is
            // separated from the body by a darker zone, because light at that angle refracts away
            // from the viewer; without it a translucent panel's edge reads as a stroke drawn on top.
            //
            // Added as premultiplied black: rgb contributes nothing and alpha rises, so it
            // composites as a darkening of whatever shows through rather than as grey paint.
            float shade = 0.0;
            if (innerShadow > 0.0) {
                float tt = clamp(sf.z, 0.0, 1.0);
                shade = innerShadow * smoothstep(0.0, 0.35, tt) * (1.0 - smoothstep(0.35, 0.75, tt));
            }
            // The edge darkens under its own highlight: a sixth power of the distance from the rim, so it hugs the edge and is exactly zero on the plateau.
            if (edgeShadow > 0.0) {
                float u = 1.0 - clamp(sf.z, 0.0, 1.0);
                float u2 = u * u;
                shade += edgeShadow * u2 * u2 * u2;
            }

            // Premultiplied: the tint contributes rgb*a, the light adds white with its own
            // alpha so it brightens without darkening what shows through.
            float3 rgb = clamp(tint.rgb * tint.a + float3(light), 0.0, 1.0);
            float  a   = clamp(tint.a + light + shade, 0.0, 1.0);
    """.trimIndent()

    /** Transmission: refract the sharp capture. Outputs colour only, no lighting and no tint. */
    val REFRACT_AGSL: String = """
        $REFRACT_UNIFORMS

        $COMMON

        half4 main(float2 fragCoord) {
            float4 sf = surfaceAt(fragCoord);
            float3 n = float3(sf.xy, normalZ(sf.xy));
            float  t = sf.z;

            $TRANSMIT_BEND
            $TAPS_PANE
            $TRANSMIT_DIM
            $TRANSMIT_GAMMA
            $TRANSMIT_GRADE
            $TRANSMIT_CAP
            // Premultiplied, so one multiply fades colour and alpha together and correctly.
            return outc * half(fadeAt(fragCoord));
        }
    """.trimIndent()

    /** The band alone, from the sharp backdrop: the bend the frost's blur would otherwise erase, blended over it by a detail alpha. */
    val RIM_AGSL: String = """
        $REFRACT_UNIFORMS
        uniform float detail;         // how much sharp content shows at the very rim; 0 is off

        $COMMON

        half4 main(float2 fragCoord) {
            float4 sf = surfaceAt(fragCoord);
            float  t = sf.z;
            // The plateau is the frost's alone.
            if (t >= 0.999) return half4(0.0);
            float3 n = float3(sf.xy, normalZ(sf.xy));

            $TRANSMIT_BEND
            $TAPS_BUBBLE
            $TRANSMIT_DIM
            $TRANSMIT_GAMMA
            $TRANSMIT_GRADE
            $TRANSMIT_CAP
            // Crisp at the rim, gone by the plateau; the square keeps the mix soft where it meets the frost.
            float u = 1.0 - t;
            float da = detail * u * u;
            return outc * half(da * fadeAt(fragCoord));
        }
    """.trimIndent()

    /** Lighting and tint. Reads no image, so it runs at full resolution and stays crisp. */
    val LIGHT_AGSL: String = """
        $LIGHT_UNIFORMS

        $COMMON

        $NOISE_FNS
        half4 main(float2 fragCoord) {
            float4 sf = surfaceAt(fragCoord);
            float2 nxy = sf.xy;

            $MICRO_STEPS
            float3 n = float3(nxy, normalZ(nxy));
            float  d = sf.w;

            // Coverage from the SDF gives a properly antialiased rounded rect, so the pane
            // needs no explicit clip of its own.
            float cov = clamp(0.5 - d, 0.0, 1.0) * fadeAt(fragCoord);
            if (cov <= 0.002) return half4(0.0);

            $LIGHT_STEPS
            return half4(half3(rgb), half(a)) * half(cov);
        }
    """.trimIndent()

    /** A bubble in one pass: the same transmission and light steps as the panes, composited in the shader. */
    val BUBBLE_AGSL: String = """
        $REFRACT_UNIFORMS
        uniform shader sharp;            // the wallpaper source itself, placed to the bubble, for the rim
        uniform float detail;            // how much sharp content shows at the very rim; 0 is off
        uniform float sharpDim;          // the window's dim, which the copy carries and the source does not
        uniform float4 tint2;            // a gradient's second tint, straight rgba
        uniform float4 tintAxis;         // the gradient's start in surface px and its direction over its length squared; zero is one tint

        $LIGHT_UNIFORMS

        $COMMON

        uniform shader field;            // the pack at the bubble's size: red its own coverage, green the distance inward from its outline
        uniform float  useField;         // above half, the field is the shape instead of the rounded rect
        uniform float  fieldRange;       // px of inward distance a full green stands for

        float fieldInward(float2 p) { return float(field.eval(p).g) * fieldRange; }

        /** surfaceAt for a pack: the same bevel and normal, read off the inward distance instead of the rounded box. */
        float4 surfaceAtField(float2 fragCoord) {
            float din = fieldInward(fragCoord);
            float t = clamp(din / max(bevel, 1.0), 0.0, 1.0);
            // On the plateau the normal is +z whatever the gradient says, so the gradient's four taps are skipped.
            if (t >= 1.0) return float4(0.0, 0.0, 1.0, -din);
            // The inward distance grows away from the edge, so the outward gradient is its negative.
            float2 g = -float2(
                fieldInward(fragCoord + float2(1.0, 0.0)) - fieldInward(fragCoord - float2(1.0, 0.0)),
                fieldInward(fragCoord + float2(0.0, 1.0)) - fieldInward(fragCoord - float2(0.0, 1.0))
            );
            float gl = length(g);
            float2 n2 = gl > 0.0001 ? g / gl : float2(0.0, -1.0);
            float2 hp = lensProfile(t);
            float s = (depth / max(bevel, 1.0)) * hp.y;
            float3 n = normalize(float3(n2 * s, 1.0));
            return float4(n.xy, t, -din);
        }

        $NOISE_FNS
        half4 main(float2 fragCoord) {
            float4 sf = useField > 0.5 ? surfaceAtField(fragCoord) : surfaceAt(fragCoord);
            float  d = sf.w;
            // Coverage shapes the whole pass, so the painter needs no clip: a pack's own edge, or the rounded box's distance.
            float cov = (useField > 0.5 ? float(field.eval(fragCoord).r) : clamp(0.5 - d, 0.0, 1.0)) * fadeAt(fragCoord);
            if (cov <= 0.002) return half4(0.0);
            float3 n = float3(sf.xy, normalZ(sf.xy));
            float  t = sf.z;

            $TRANSMIT_BEND
            $TAPS_BUBBLE
            $TAPS_SHARP
            $TRANSMIT_DIM
            $TRANSMIT_GAMMA
            $TRANSMIT_GRADE
            $TRANSMIT_CAP
            // Float from here: the composite mixes half and float, which AGSL need not accept.
            float4 tr = float4(outc);

            float2 nxy = sf.xy;
            $MICRO_STEPS
            n = float3(nxy, normalZ(nxy));

            $LIGHT_STEPS
            // A gradient tints each pixel with its own mix of the two, under the same light.
            if (tintAxis.z != 0.0 || tintAxis.w != 0.0) {
                float4 tg = mix(tint, tint2, clamp(dot(fragCoord - tintAxis.xy, tintAxis.zw), 0.0, 1.0));
                rgb = clamp(tg.rgb * tg.a + float3(light), 0.0, 1.0);
                a   = clamp(tg.a + light + shade, 0.0, 1.0);
            }
            // Light over transmission, premultiplied source-over; one coverage for everything, applied last.
            float3 crgb = rgb + tr.rgb * (1.0 - a);
            float  ca   = a + tr.a * (1.0 - a);
            return half4(half3(crgb), half(ca)) * half(cov);
        }
    """.trimIndent()

    /** The cap alone over a flat stamp's copy, so a frost that bends nothing still matches the glass beside it. */
    val CAP_AGSL: String = """
        uniform shader content;
        uniform float capKnee;
        uniform float capCeil;

        half4 main(float2 fragCoord) {
            half4 outc = content.eval(fragCoord);
            $TRANSMIT_CAP
            return outc;
        }
    """.trimIndent()

    /** iOS style's transmission: the capture arrives blurred, is bent inward along the normal and toned under a fill (adaptive_liquid_glass, MIT). */
    val IOS_AGSL: String = """
        uniform shader content;
        uniform float2 size;
        uniform float radius;
        uniform float lensBand;
        uniform float lensDecay;
        uniform float lensStrength;
        uniform float lensSizeRef;
        uniform float wideSigma;
        uniform float wideMixEdge;
        uniform float wideMixCentre;
        uniform float wideSizeRef;
        uniform float wideSizeDrop;
        uniform float saturation;
        uniform float4 toneA;
        uniform float4 toneB;
        uniform float tone8;
        uniform float3 fillColor;
        uniform float fillOpacity;
        uniform float dimAmt;
        uniform float ambientLift;

        float sdPane(float2 p) {
            float2 hs = size * 0.5;
            float r = min(radius, min(hs.x, hs.y));
            float2 q = abs(p - hs) - hs + r;
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
        }

        float3 tap(float2 p) {
            return float3(content.eval(clamp(p, float2(0.5), size - 0.5)).rgb);
        }

        float3 toneLut(float3 c) {
            float3 c8 = c * 8.0;
            return float3(toneA.x)
                + (toneA.y - toneA.x) * clamp(c8, 0.0, 1.0)
                + (toneA.z - toneA.y) * clamp(c8 - 1.0, 0.0, 1.0)
                + (toneA.w - toneA.z) * clamp(c8 - 2.0, 0.0, 1.0)
                + (toneB.x - toneA.w) * clamp(c8 - 3.0, 0.0, 1.0)
                + (toneB.y - toneB.x) * clamp(c8 - 4.0, 0.0, 1.0)
                + (toneB.z - toneB.y) * clamp(c8 - 5.0, 0.0, 1.0)
                + (toneB.w - toneB.z) * clamp(c8 - 6.0, 0.0, 1.0)
                + (tone8 - toneB.w) * clamp(c8 - 7.0, 0.0, 1.0);
        }

        half4 main(float2 p) {
            float d = sdPane(p);
            float2 g = float2(sdPane(p + float2(1.0, 0.0)) - sdPane(p - float2(1.0, 0.0)),
                              sdPane(p + float2(0.0, 1.0)) - sdPane(p - float2(0.0, 1.0))) + float2(1e-6);
            float2 nrm = g / length(g);
            float halfMin = 0.5 * min(size.x, size.y);
            float depth = -d;
            // The lens: exponential with depth, cut to 0 at the band, so the rim shows a compressed copy of the inside.
            float band = max(lensBand, 1.0);
            float decay = max(lensDecay, 0.001);
            float sc = lensSizeRef > 0.0 ? min(1.0, halfMin / lensSizeRef) : 1.0;
            float cut = exp(-band / decay);
            float ls = max(decay * sc, 0.001);
            float v = max(exp(-max(depth, 0.0) / ls) - cut, 0.0) / max(1.0 - cut, 0.000001);
            float lensAmt = lensStrength * band * sc * v;
            float2 sp = p + nrm * lensAmt;
            float3 base = tap(sp);
            float3 col = base;
            // The wide tail of the frost, 16 taps on two rings, weighted by the depth of the point the lens samples.
            float hmw = max(halfMin, 1.0);
            float wideW = wideMixEdge + (wideMixCentre - wideMixEdge) * (depth - lensAmt) / hmw;
            if (wideSizeRef > 0.0) wideW -= wideSizeDrop * max(0.0, 1.0 - hmw / wideSizeRef);
            wideW = wideSigma > 0.0 ? clamp(wideW, 0.0, 1.0) : 0.0;
            if (wideW > 0.0) {
                float3 ring1 = float3(0.0);
                for (int i = 0; i < 6; i++) {
                    float a = float(i) * 1.0471976;
                    ring1 += tap(sp + (wideSigma * 1.0823922) * float2(cos(a), sin(a)));
                }
                float3 ring2 = float3(0.0);
                for (int i = 0; i < 10; i++) {
                    float a = 0.31415927 + float(i) * 0.62831853;
                    ring2 += tap(sp + (wideSigma * 2.6131259) * float2(cos(a), sin(a)));
                }
                col = mix(col, ring1 * (0.8535534 / 6.0) + ring2 * (0.1464466 / 10.0), wideW);
            }
            float luma = dot(col, float3(0.2126, 0.7152, 0.0722));
            col = mix(float3(luma), col, saturation);
            col = toneLut(col);
            float preFill = dot(col, float3(0.2126, 0.7152, 0.0722));
            col = mix(col, fillColor, fillOpacity);
            col *= (1.0 - dimAmt);
            // The whole glass lightens with the average brightness behind it, less where the glass is already light.
            if (ambientLift != 0.0) {
                float al = 0.0;
                for (int i = 0; i < 3; i++) {
                    for (int j = 0; j < 3; j++) {
                        al += dot(tap(size * (float2(float(i), float(j)) + 0.5) / 3.0), float3(0.2126, 0.7152, 0.0722));
                    }
                }
                col += ambientLift * max(al / 9.0 - 0.2, 0.0) * (1.0 - 0.6 * preFill);
            }
            return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
        }
    """.trimIndent()

    /** iOS style's rim: a hairline mixed toward white, drawn at full resolution like the light pass. */
    val IOS_RIM_AGSL: String = """
        uniform float2 size;
        uniform float radius;
        uniform float rimMix;
        uniform float rimWidth;
        uniform float rimCut;

        half4 main(float2 p) {
            float2 hs = size * 0.5;
            float r = min(radius, min(hs.x, hs.y));
            float2 q = abs(p - hs) - hs + r;
            float depth = -(length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r);
            float ra = rimMix * clamp(1.0 - depth / max(rimWidth, 0.001), 0.0, 1.0)
                * (1.0 - smoothstep(rimCut - 0.5, rimCut + 0.5, depth));
            return half4(half(ra));
        }
    """.trimIndent()

    /** iOS style's held tab lens: the bar and the page just past it, bent outward at the rim and opaque inside (adaptive_liquid_glass, MIT). */
    val IOS_LENS_AGSL: String = """
        uniform shader content;
        uniform float2 size;
        uniform float4 lens;
        uniform float2 bandY;
        uniform float4 prof;
        uniform float decayPx;
        uniform float2 dispv;
        uniform float2 post;
        uniform float4 toneA;
        uniform float4 toneB;
        uniform float tone8;
        uniform float dimAmt;
        uniform float4 rimp;
        uniform float vert;

        float field(float2 p) {
            float2 h = lens.zw;
            float r = min(h.x, h.y);
            float2 q = abs(p - lens.xy) - (h - float2(r));
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
        }

        float2 inBand(float2 p) {
            return float2(p.x, clamp(p.y, bandY.x, bandY.y));
        }

        float3 tap(float2 p) {
            return float3(content.eval(clamp(p, float2(0.5), size - 0.5)).rgb);
        }

        float3 toneLut(float3 c) {
            float3 c8 = c * 8.0;
            return float3(toneA.x)
                + (toneA.y - toneA.x) * clamp(c8, 0.0, 1.0)
                + (toneA.z - toneA.y) * clamp(c8 - 1.0, 0.0, 1.0)
                + (toneA.w - toneA.z) * clamp(c8 - 2.0, 0.0, 1.0)
                + (toneB.x - toneA.w) * clamp(c8 - 3.0, 0.0, 1.0)
                + (toneB.y - toneB.x) * clamp(c8 - 4.0, 0.0, 1.0)
                + (toneB.z - toneB.y) * clamp(c8 - 5.0, 0.0, 1.0)
                + (toneB.w - toneB.z) * clamp(c8 - 6.0, 0.0, 1.0)
                + (tone8 - toneB.w) * clamp(c8 - 7.0, 0.0, 1.0);
        }

        half4 main(float2 px) {
            float d = field(px);
            float inside = 1.0 - smoothstep(-0.75, 0.75, d);
            if (inside <= 0.0) {
                return half4(0.0);
            }
            float fxp = field(px + float2(1.0, 0.0));
            float fxm = field(px - float2(1.0, 0.0));
            float fyp = field(px + float2(0.0, 1.0));
            float fym = field(px - float2(0.0, 1.0));
            float2 grad = float2(fxp - fxm, fyp - fym) + float2(1e-6);
            float gradLen = length(grad);
            float2 nrmO = grad / gradLen;
            // The inscribed ellipse's normal bends: the bands are thickest mid-lens and thin to nothing at the ends.
            float2 hr = max(lens.zw, float2(1.0));
            float2 ne = (px - lens.xy) / (hr * hr);
            float2 nrm = normalize(ne / max(length(ne), 1e-6));

            float depth = -d;
            float band = max(prof.x, 1.0);
            float cut = exp(-band / decayPx);
            float ex = exp(-max(depth, 0.0) / decayPx);
            float v = max(ex - cut, 0.0) / max(1.0 - cut, 1e-6);
            float lensK = prof.y * band;
            float lensAmt = lensK * v;
            float dLens = v > 0.0 ? -lensK * ex / decayPx / max(1.0 - cut, 1e-6) : 0.0;
            float le = prof.z * exp(-max(depth, 0.0) / max(prof.w, 1e-3));
            lensAmt -= le;
            dLens += le / max(prof.w, 1e-3);
            float wv = 1.0 - vert * smoothstep(0.0, 0.7, abs(nrm.x));
            lensAmt *= wv;
            dLens *= wv;
            float2 sp = px + nrm * lensAmt;
            float outBand = sp.y;
            sp = inBand(sp);
            outBand = clamp(abs(outBand - sp.y) * 0.5, 0.0, 1.0);

            float3 base = tap(sp);
            float3 col = base;
            // The light blur after the bend, stretched by the compression so the squeezed band averages out.
            if (post.x >= 0.25) {
                float lap = fxp + fxm + fyp + fym - 4.0 * d;
                float kappa = lap / max(0.5 * gradLen, 1e-3);
                float ja = clamp(1.0 - dLens, -4.0, 4.0) * post.x;
                float jb = clamp(1.0 + lensAmt * kappa, -4.0, 4.0) * post.x;
                float2 tng = float2(-nrm.y, nrm.x);
                col = base * 0.44444445;
                for (int i = 0; i < 3; i++) {
                    float on = float(i - 1) * 1.7320508;
                    float wn = i == 1 ? 0.6666667 : 0.1666667;
                    for (int j = 0; j < 3; j++) {
                        float ot = float(j - 1) * 1.7320508;
                        float wt = j == 1 ? 0.6666667 : 0.1666667;
                        float w = (i == 1 && j == 1) ? 0.0 : wn * wt;
                        col += w * tap(sp + nrm * (ja * on) + tng * (jb * ot));
                    }
                }
            }
            float3 coreOff = col - base;
            float2 disp = nrm * lensAmt * dispv.x + float2(-nrmO.y, nrmO.x) * lensAmt * dispv.y;
            disp.y *= 1.0 - outBand * post.y;
            col.r = mix(col.r, tap(inBand(sp + disp)).r + coreOff.r, v);
            float3 sm = tap(inBand(sp - disp)) + coreOff;
            col.b = mix(col.b, sm.b, v);

            col = toneLut(col);
            col *= (1.0 - dimAmt);
            float ra = rimp.x * clamp(1.0 - depth / max(rimp.y, 1e-3), 0.0, 1.0)
                * (1.0 - smoothstep(rimp.z - 0.5, rimp.z + 0.5, depth));
            float sx = rimp.w * nrm.x;
            col += (float3(1.0 + sx, 1.0, 1.0 - sx) - col) * ra;
            return half4(half3(clamp(col, 0.0, 1.0) * inside), half(inside));
        }
    """.trimIndent()

    /** iOS style's tabs inside the held lens: the tinted copy pulled in toward the round ends, split and softened there, clipped to the lens. */
    val IOS_LENS_INK_AGSL: String = """
        uniform shader content;
        uniform float2 size;
        uniform float4 lens;
        uniform float4 prof;
        uniform float rb0;
        uniform float aa;

        float field(float2 p) {
            float2 h = lens.zw;
            float r = min(h.x, h.y);
            float2 q = abs(p - lens.xy) - (h - float2(r));
            return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
        }

        float4 tex(float2 p) {
            return float4(content.eval(clamp(p, float2(0.5), size - 0.5)));
        }

        half4 main(float2 px) {
            float d = field(px);
            float inside = 1.0 - smoothstep(-aa, aa, d);
            if (inside <= 0.0) {
                return half4(0.0);
            }
            float2 grad = float2(field(px + float2(0.5, 0.0)) - field(px - float2(0.5, 0.0)),
                                 field(px + float2(0.0, 0.5)) - field(px - float2(0.0, 0.5)));
            float2 nrm = grad / max(length(grad), 1e-6);
            float depth = max(-d, 0.0);
            float band = max(prof.y, 1.0);
            float decay = max(prof.x, 1e-3);
            float cut = exp(-band / decay);
            float ex = exp(-depth / decay);
            float v = max(ex - cut, 0.0) / max(1.0 - cut, 1e-6);
            float lensAmt = prof.z * band * v;
            float wx = smoothstep(0.0, 0.7, abs(nrm.x));
            lensAmt *= wx;
            float2 sp = px + nrm * lensAmt;
            float2 disp = nrm * lensAmt * abs(prof.w);
            float rb = rb0 * v * wx;
            float2 tng = float2(-nrm.y, nrm.x);
            float4 c = float4(0.0);
            float wsum = 0.0;
            for (int i = 0; i < 7; i++) {
                float2 o = float2(0.0);
                float w = 1.0;
                if (i > 0) {
                    float a = float(i - 1) * 1.0471976;
                    o = (nrm * cos(a) + tng * sin(a)) * rb;
                    w = 0.75;
                }
                if (i == 0 || rb >= 0.25) {
                    float4 m = tex(sp + o);
                    float4 a1 = tex(sp + o + disp);
                    float4 b1 = tex(sp + o - disp);
                    m.r = mix(m.r, a1.r, v);
                    m.b = mix(m.b, b1.b, v);
                    m.a = max(m.a, mix(m.a, max(a1.a, b1.a), v));
                    c += m * w;
                    wsum += w;
                }
            }
            c /= wsum;
            return half4(c * inside);
        }
    """.trimIndent()

    /** iOS style's tab row over the bar's glass: the glow, the pill re-toning the glass, then the glyphs vibrant over it, none under the lens (adaptive_liquid_glass, MIT). */
    val IOS_ROW_AGSL: String = """
        uniform shader content;
        uniform shader glyphs;
        uniform float2 size;
        uniform float4 pill;
        uniform float pillAmt;
        uniform float3 pillTone;
        uniform float4 glow;
        uniform float4 hole;
        uniform float4 sel;
        uniform float4 park;
        uniform float4 parkLabel;
        uniform float3 vibL;
        uniform float2 vibT;
        uniform float aa;

        float capsule(float2 p, float4 r) {
            float2 c = (r.xy + r.zw) * 0.5;
            float2 h = max((r.zw - r.xy) * 0.5, float2(0.0));
            float rad = min(h.x, h.y);
            float2 q = abs(p - c) - (h - float2(rad));
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - rad;
        }

        float lum(float3 c) {
            return dot(c, float3(0.3, 0.59, 0.11));
        }

        half4 main(float2 p) {
            float3 c = float3(content.eval(p).rgb);
            if (glow.w > 0.0) {
                float2 d = p - glow.xy;
                float a = glow.w * exp(-dot(d, d) / max(2.0 * glow.z * glow.z, 1.0));
                c = c + (float3(1.0) - c) * a;
            }
            if (pillAmt > 0.0) {
                float cov = pillAmt * (1.0 - smoothstep(-aa, aa, capsule(p, pill)));
                if (cov > 0.0) {
                    float3 t = clamp(pillTone.x * pow(max(c, float3(0.0)), float3(pillTone.y)) + float3(pillTone.z), 0.0, 1.0);
                    c = mix(c, t, cov);
                }
            }
            half4 g = glyphs.eval(p);
            float ga = float(g.a) * smoothstep(-aa, aa, capsule(p, hole));
            if (ga > 0.0) {
                float3 gc = float3(g.rgb) / max(float(g.a), 1e-4);
                float inSel = step(sel.x, p.x) * step(p.x, sel.z) * step(sel.y, p.y) * step(p.y, sel.w);
                // While a lens is up the selected tab takes the others' colours and their vibrancy.
                if (inSel > 0.5 && park.w > 0.5) {
                    gc = p.y < parkLabel.w ? park.rgb : parkLabel.rgb;
                    inSel = 0.0;
                }
                float3 v;
                if (inSel > 0.5) {
                    v = clamp(gc + vibT.x * (c - float3(vibT.y)), 0.0, 1.0);
                } else {
                    float lb = lum(c);
                    float l = lum(gc) + vibL.x * (lb - vibL.y);
                    v = clamp(float3(l) + vibL.z * (c - float3(lb)), 0.0, 1.0);
                }
                c = mix(c, v, ga);
            }
            return half4(half3(clamp(c, 0.0, 1.0)), 1.0);
        }
    """.trimIndent()

    /** iOS style on a stamp: the wallpaper copy bent inward and toned as the panes' program does, the hairline inside, coverage from its own shape (adaptive_liquid_glass, MIT). */
    val IOS_STAMP_AGSL: String = """
        uniform shader content;
        uniform shader soft;
        uniform shader field;
        uniform float useField;
        uniform float fieldRange;
        uniform float2 size;
        uniform float4 radii;
        uniform float2 fadeTop;
        uniform float deepMix;
        uniform float copyDim;
        uniform float lensBand;
        uniform float lensDecay;
        uniform float lensStrength;
        uniform float lensSizeRef;
        uniform float saturation;
        uniform float4 toneA;
        uniform float4 toneB;
        uniform float tone8;
        uniform float3 fillColor;
        uniform float fillOpacity;
        uniform float dimAmt;
        uniform float ambient;
        uniform float4 tint;
        uniform float4 tint2;
        uniform float4 tintAxis;
        uniform float3 rim;

        float sdStamp(float2 p) {
            float2 hs = size * 0.5;
            float2 c = p - hs;
            float r = (c.x < 0.0) ? ((c.y < 0.0) ? radii.x : radii.w) : ((c.y < 0.0) ? radii.y : radii.z);
            r = min(r, min(hs.x, hs.y));
            float2 q = abs(c) - hs + r;
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
        }

        float3 toneLut(float3 c) {
            float3 c8 = c * 8.0;
            return float3(toneA.x)
                + (toneA.y - toneA.x) * clamp(c8, 0.0, 1.0)
                + (toneA.z - toneA.y) * clamp(c8 - 1.0, 0.0, 1.0)
                + (toneA.w - toneA.z) * clamp(c8 - 2.0, 0.0, 1.0)
                + (toneB.x - toneA.w) * clamp(c8 - 3.0, 0.0, 1.0)
                + (toneB.y - toneB.x) * clamp(c8 - 4.0, 0.0, 1.0)
                + (toneB.z - toneB.y) * clamp(c8 - 5.0, 0.0, 1.0)
                + (toneB.w - toneB.z) * clamp(c8 - 6.0, 0.0, 1.0)
                + (tone8 - toneB.w) * clamp(c8 - 7.0, 0.0, 1.0);
        }

        float inwardAt(float2 q) { return float(field.eval(q).g) * fieldRange; }

        // The two copies mixed to the recipe's frost for this size; the light one carries the dim already.
        float3 copyAt(float2 p) {
            float2 s = clamp(p, float2(0.5), size - 0.5);
            if (deepMix <= 0.001) return float3(soft.eval(s).rgb);
            float3 deep = float3(content.eval(s).rgb) * (1.0 - copyDim);
            if (deepMix >= 0.999) return deep;
            return mix(float3(soft.eval(s).rgb), deep, deepMix);
        }

        half4 main(float2 p) {
            float cov;
            float depth;
            if (useField > 0.5) {
                half4 f = field.eval(p);
                cov = float(f.r);
                depth = float(f.g) * fieldRange;
            } else {
                float d = sdStamp(p);
                cov = clamp(0.5 - d, 0.0, 1.0);
                depth = -d;
            }
            if (fadeTop.y > 0.0) cov *= clamp((p.y - fadeTop.x) / fadeTop.y, 0.0, 1.0);
            if (cov <= 0.002) return half4(0.0);
            float2 sp = p;
            // The panes' lens: exponential with depth and cut to 0 at its band, so the rim shows a compressed copy of the inside.
            float sc = lensSizeRef > 0.0 ? min(1.0, 0.5 * min(size.x, size.y) / lensSizeRef) : 1.0;
            float band = max(lensBand, 1.0);
            if (useField < 0.5 && lensStrength != 0.0 && depth < band * sc) {
                float2 g = float2(sdStamp(p + float2(1.0, 0.0)) - sdStamp(p - float2(1.0, 0.0)),
                                  sdStamp(p + float2(0.0, 1.0)) - sdStamp(p - float2(0.0, 1.0))) + float2(1e-6);
                float decay = max(lensDecay, 0.001);
                float cut = exp(-band / decay);
                float v = max(exp(-max(depth, 0.0) / max(decay * sc, 0.001)) - cut, 0.0) / max(1.0 - cut, 0.000001);
                sp = p + (g / length(g)) * (lensStrength * band * sc * v);
            }
            // A pack bends along its own outline, ending inside the field's range, where its distance stops.
            float fband = min(band * sc, fieldRange - 2.0);
            if (useField > 0.5 && lensStrength != 0.0 && depth < fband) {
                // Wide taps: the field's outline is stepped, and a tight cross combs the bend along it.
                float tl = inwardAt(p + float2(-5.0, -5.0));
                float tr = inwardAt(p + float2(5.0, -5.0));
                float bl = inwardAt(p + float2(-5.0, 5.0));
                float br = inwardAt(p + float2(5.0, 5.0));
                float2 g = float2((tl + bl) - (tr + br), (tl + tr) - (bl + br));
                float gl = length(g);
                float decay = max(lensDecay * sc, 0.001);
                float cut = exp(-fband / decay);
                float v = max(exp(-max(depth, 0.0) / decay) - cut, 0.0) / max(1.0 - cut, 0.000001);
                if (gl > 0.0001) sp = p + (g / gl) * (lensStrength * fband * v);
            }
            float3 col = copyAt(sp);
            float luma = dot(col, float3(0.2126, 0.7152, 0.0722));
            col = mix(float3(luma), col, saturation);
            col = toneLut(col);
            float preFill = dot(col, float3(0.2126, 0.7152, 0.0722));
            col = mix(col, fillColor, fillOpacity);
            col *= (1.0 - dimAmt);
            col += ambient * (1.0 - 0.6 * preFill);
            float4 tg = tint;
            if (tintAxis.z != 0.0 || tintAxis.w != 0.0) tg = mix(tint, tint2, clamp(dot(p - tintAxis.xy, tintAxis.zw), 0.0, 1.0));
            col = clamp(mix(col, tg.rgb, tg.a), 0.0, 1.0);
            // The hairline: the outer pixels mixed toward white, cut short of the ramp's end.
            float ra = rim.x * clamp(1.0 - depth / max(rim.y, 0.001), 0.0, 1.0) * (1.0 - smoothstep(rim.z - 0.5, rim.z + 0.5, depth));
            col += (float3(1.0) - col) * ra;
            return half4(half3(col * cov), half(cov));
        }
    """.trimIndent()

    /** Latched once a program fails to compile, so the failure is not retried per surface. */
    private var refractFailed = false
    private var lightFailed = false
    private var bubbleFailed = false
    private var rimFailed = false
    private var capFailed = false
    private var iosFailed = false
    private var iosRimFailed = false
    private var iosLensFailed = false
    private var iosLensInkFailed = false
    private var iosRowFailed = false
    private var iosStampFailed = false

    /** The hook's ledger hears a compile failure; logcat alone is invisible from the module log. */
    var onCompileFailure: ((what: String, t: Throwable) -> Unit)? = null

    /** And a success, so a device check can tell which programs compiled. */
    var onCompiled: ((what: String) -> Unit)? = null

    /** True when this device can run the refraction tier at all. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun compile(src: String, what: String): RuntimeShader? =
        runCatching { RuntimeShader(src) }
            .onSuccess { runCatching { onCompiled?.invoke(what) } }
            .onFailure {
                Log.e(TAG, "AGSL $what failed to compile; falling back", it)
                runCatching { onCompileFailure?.invoke(what, it) }
            }
            .getOrNull()

    /** A fresh transmission shader per surface, never shared: uniforms live on the shader, last caller wins. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newRefractShader(): RuntimeShader? {
        if (refractFailed) return null
        val rs = compile(REFRACT_AGSL, "refract")
        if (rs == null) refractFailed = true
        return rs
    }

    /** A fresh light shader for one surface. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newLightShader(): RuntimeShader? {
        if (lightFailed) return null
        val rs = compile(LIGHT_AGSL, "light")
        if (rs == null) lightFailed = true
        return rs
    }

    /** A fresh one-pass bubble shader; null falls the painter back to the two pane programs. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newBubbleShader(): RuntimeShader? {
        if (bubbleFailed) return null
        val rs = compile(BUBBLE_AGSL, "bubble")
        if (rs == null) bubbleFailed = true
        return rs
    }

    /** A fresh rim shader for one pane; null falls the pane back to the frost alone. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newRimShader(): RuntimeShader? {
        if (rimFailed) return null
        val rs = compile(RIM_AGSL, "rim")
        if (rs == null) rimFailed = true
        return rs
    }

    /** A fresh cap shader for the flat stamps; null leaves them drawing their bitmap plain. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newCapShader(): RuntimeShader? {
        if (capFailed) return null
        val rs = compile(CAP_AGSL, "cap")
        if (rs == null) capFailed = true
        return rs
    }

    /** A fresh iOS transmission shader for one pane; null leaves the pane on Apple's frost without the bend. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newIosShader(): RuntimeShader? {
        if (iosFailed) return null
        val rs = compile(IOS_AGSL, "ios")
        if (rs == null) iosFailed = true
        return rs
    }

    /** A fresh iOS rim shader for one pane; null draws its hairline as a stroke instead. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newIosRimShader(): RuntimeShader? {
        if (iosRimFailed) return null
        val rs = compile(IOS_RIM_AGSL, "ios rim")
        if (rs == null) iosRimFailed = true
        return rs
    }

    /** A fresh held-lens glass shader; null draws the frost lens instead. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newIosLensShader(): RuntimeShader? {
        if (iosLensFailed) return null
        val rs = compile(IOS_LENS_AGSL, "ios lens")
        if (rs == null) iosLensFailed = true
        return rs
    }

    /** A fresh held-lens tab shader; null draws the frost lens instead. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newIosLensInkShader(): RuntimeShader? {
        if (iosLensInkFailed) return null
        val rs = compile(IOS_LENS_INK_AGSL, "ios lens ink")
        if (rs == null) iosLensInkFailed = true
        return rs
    }

    /** A fresh tab-row shader; null leaves WhatsApp's own row and the flat pill. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newIosRowShader(): RuntimeShader? {
        if (iosRowFailed) return null
        val rs = compile(IOS_ROW_AGSL, "ios row")
        if (rs == null) iosRowFailed = true
        return rs
    }

    /** A fresh iOS stamp shader for one painter; null leaves its stamps on the plain iOS frost. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun newIosStampShader(): RuntimeShader? {
        if (iosStampFailed) return null
        val rs = compile(IOS_STAMP_AGSL, "ios stamp")
        if (rs == null) iosStampFailed = true
        return rs
    }

    /** The shared prelude, for a program of its own that has to draw on the same geometry. */
    internal fun sharedPrelude(): String = COMMON

    /** The band after the corner-radius cap, shared so nothing disagrees; wider grows corner hemispheres. */
    fun effectiveBevel(params: GlassParams, w: Int, h: Int): Float {
        // The floor in dp at the surface's own density; a hard-coded density mis-sizes it off-device.
        val radiusCap = maxOf(params.cornerRadius, 12f * params.density)
        return params.bevelThickness
            .coerceAtMost(radiusCap)
            .coerceIn(1f, maxOf(1f, minOf(w, h) * 0.5f))
    }

    /** Geometry uniforms for every program, in one place so the passes agree where the bevel is. */
    private fun setGeometry(
        rs: RuntimeShader,
        params: GlassParams,
        w: Int,
        h: Int,
        es: Float,
        /** Thins the glass while a surface assembles, so the bend grows in with the frost; 1 is the settled slab. */
        lensScale: Float = 1f,
    ) {
        val bevel = effectiveBevel(params, w, h)
        // Everything divides by es, the pass's resolution divisor, here so both passes agree on the bevel.
        rs.setFloatUniform("size", w / es, h / es)
        val rr = params.cornerRadii
        if (rr != null && rr.size == 4) {
            rs.setFloatUniform("radii", rr[0] / es, rr[1] / es, rr[2] / es, rr[3] / es)
        } else {
            val r = params.cornerRadius / es
            rs.setFloatUniform("radii", r, r, r, r)
        }
        rs.setFloatUniform("bevel", bevel / es)
        rs.setFloatUniform("depth", (bevel * params.depthRatio * lensScale / es).coerceAtLeast(0.01f))
        // Round the corner ridges over about a third of the band, clamped in screen px so every pass agrees.
        rs.setFloatUniform("cornerSmooth", (bevel * 0.35f).coerceIn(2f, 64f) / es)
        // Scaled by es like every other length, or a fade in full-res px covers the wrong rows.
        rs.setFloatUniform(
            "expand",
            params.edgeExpandLeft / es, params.edgeExpandTop / es,
            params.edgeExpandRight / es, params.edgeExpandBottom / es,
        )
        rs.setFloatUniform("fadeTop", params.fadeTopOffsetPx / es, params.fadeTopLenPx / es)
    }

    /** Wrap one surface's transmission shader as an effect. Chain the blur after this, never before. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun buildRefractEffect(
        rs: RuntimeShader,
        params: GlassParams,
        w: Int,
        h: Int,
        es: Float = 1f,
        lensScale: Float = 1f,
    ): RenderEffect {
        applyRefractUniforms(rs, params, w, h, es, lensScale = lensScale)
        return RenderEffect.createRuntimeShaderEffect(rs, "content")
    }

    /** The rim pass: the transmission uniforms at the pass's divisor plus the detail alpha the pane hands in. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun applyRimUniforms(rs: RuntimeShader, params: GlassParams, w: Int, h: Int, dim: Float, detail: Float, es: Float = 1f) {
        applyRefractUniforms(rs, params, w, h, es, dim)
        // No fringe on the sharp source yet: on a crisp rim it would read as a double image, and one tap is cheaper.
        rs.setFloatUniform("dispersion", 0f)
        rs.setFloatUniform("detail", detail.coerceIn(0f, 1f))
    }

    /** Transmission uniforms without the RenderEffect wrap, so bitmap-backed bubbles run the same program. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun applyRefractUniforms(
        rs: RuntimeShader,
        params: GlassParams,
        w: Int,
        h: Int,
        es: Float = 1f,
        dim: Float = 0f,
        lensScale: Float = 1f,
    ) {
        setGeometry(rs, params, w, h, es, lensScale)
        rs.setFloatUniform("dim", dim.coerceIn(0f, 1f))
        rs.setFloatUniform("ior", params.ior)
        rs.setFloatUniform("dispersion", params.dispersion)
        rs.setFloatUniform("magnify", params.magnify)
        rs.setFloatUniform("maxDisplace", (params.maxDisplacePx * lensScale / es).coerceAtLeast(0.5f))
        rs.setFloatUniform("transGamma", params.transGamma)
        rs.setFloatUniform("saturation", params.saturation)
        rs.setFloatUniform("bloom", params.bloom)
        rs.setFloatUniform("bloomThreshold", params.bloomThreshold)
        setCapUniforms(rs, params.brightCap)
    }

    // The ceiling at full strength and how far it rises as the strength falls; the knee is a fixed share of the ceiling.
    private const val CAP_CEIL_STRONG = 0.10f
    private const val CAP_CEIL_RANGE = 0.30f
    private const val CAP_KNEE_SHARE = 0.45f

    /** One curve for every program: 0 is off, and the ceiling falls as the strength rises. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun setCapUniforms(rs: RuntimeShader, strength: Float) {
        val ceil = capCeil(strength)
        rs.setFloatUniform("capCeil", ceil)
        rs.setFloatUniform("capKnee", capKnee(ceil))
    }

    /** The cap's ceiling at [strength], 0 when off; the bubble ink's estimate reads the same curve. */
    fun capCeil(strength: Float): Float {
        val s = strength.coerceIn(0f, 1f)
        return if (s > 0f) CAP_CEIL_STRONG + CAP_CEIL_RANGE * (1f - s) else 0f
    }

    /** Where the cap starts easing under [ceil]. */
    fun capKnee(ceil: Float): Float = ceil * CAP_KNEE_SHARE

    /** The iOS transmission at the pass's divisor; dp lengths become pass pixels, [lensScale] thins the bend while a pane assembles, and [light] is the bar's held look. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun applyIosUniforms(
        rs: RuntimeShader,
        ios: IosRecipe,
        density: Float,
        w: Int,
        h: Int,
        radius: Float,
        es: Float,
        lensScale: Float,
        light: Float,
        /** False drops the wide tail, for a pane whose frost is held under the recipe's. */
        tail: Boolean = true,
    ) {
        val px = density / es
        rs.setFloatUniform("size", w / es, h / es)
        rs.setFloatUniform("radius", radius / es)
        rs.setFloatUniform("lensBand", ios.lensBand * px)
        rs.setFloatUniform("lensDecay", ios.lensDecay * px)
        rs.setFloatUniform("lensStrength", ios.lensStrength * lensScale)
        rs.setFloatUniform("lensSizeRef", ios.lensSizeRef * px)
        rs.setFloatUniform("wideSigma", if (tail) ios.wideSigma * px else 0f)
        rs.setFloatUniform("wideMixEdge", ios.wideMixEdge)
        rs.setFloatUniform("wideMixCentre", ios.wideMixCentre)
        rs.setFloatUniform("wideSizeRef", ios.wideSizeRef * px)
        rs.setFloatUniform("wideSizeDrop", ios.wideSizeDrop)
        rs.setFloatUniform("saturation", ios.saturation)
        val t = ios.toneAt(light, iosTone)
        rs.setFloatUniform("toneA", t[0], t[1], t[2], t[3])
        rs.setFloatUniform("toneB", t[4], t[5], t[6], t[7])
        rs.setFloatUniform("tone8", t[8])
        val c = ios.fillAt(light)
        rs.setFloatUniform("fillColor", ((c shr 16) and 0xFF) / 255f, ((c shr 8) and 0xFF) / 255f, (c and 0xFF) / 255f)
        rs.setFloatUniform("fillOpacity", ios.fillOpacityAt(minOf(w, h) * 0.5f / density, light))
        rs.setFloatUniform("dimAmt", ios.dim)
        rs.setFloatUniform("ambientLift", ios.ambientLift)
    }

    /** The iOS rim at full resolution; [alpha] follows the pane's materialize. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun applyIosRimUniforms(rs: RuntimeShader, ios: IosRecipe, density: Float, w: Int, h: Int, radius: Float, alpha: Float) {
        rs.setFloatUniform("size", w.toFloat(), h.toFloat())
        rs.setFloatUniform("radius", radius)
        rs.setFloatUniform("rimMix", ios.rimMix * alpha)
        rs.setFloatUniform("rimWidth", ios.rimMixWidth * density)
        rs.setFloatUniform("rimCut", ios.rimMixCut * density)
    }

    /** A stamp's recipe in its own pixels; the painter pushes the per-stamp rest. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun applyIosStampRecipe(rs: RuntimeShader, ios: IosRecipe, density: Float) {
        rs.setFloatUniform("lensBand", ios.lensBand * density)
        rs.setFloatUniform("lensDecay", ios.lensDecay * density)
        rs.setFloatUniform("lensStrength", ios.lensStrength)
        rs.setFloatUniform("lensSizeRef", ios.lensSizeRef * density)
        rs.setFloatUniform("saturation", ios.saturation)
        val t = ios.tone
        rs.setFloatUniform("toneA", t[0], t[1], t[2], t[3])
        rs.setFloatUniform("toneB", t[4], t[5], t[6], t[7])
        rs.setFloatUniform("tone8", t[8])
        val c = ios.fillColor
        rs.setFloatUniform("fillColor", red(c), green(c), blue(c))
        rs.setFloatUniform("dimAmt", ios.dim)
        rs.setFloatUniform("rim", ios.rimMix, ios.rimMixWidth * density, ios.rimMixCut * density)
    }

    /** The held lens in its window's pixels, centred there; [bend] scales every bend term and the rim so the lens grows into its optics, and the band clamp is off while the lens has no overhang. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun applyIosLensUniforms(
        rs: RuntimeShader,
        lens: IosLensRecipe,
        density: Float,
        winW: Int,
        winH: Int,
        halfW: Float,
        halfH: Float,
        bandTop: Float,
        bandBottom: Float,
        bend: Float,
    ) {
        val d = density
        rs.setFloatUniform("size", winW.toFloat(), winH.toFloat())
        rs.setFloatUniform("lens", winW / 2f, winH / 2f, halfW, halfH)
        rs.setFloatUniform("bandY", bandTop, bandBottom)
        rs.setFloatUniform("prof", lens.band * d, lens.strength * bend, lens.edge * d * bend, lens.edgeDecay * d)
        rs.setFloatUniform("decayPx", lens.decay * d)
        rs.setFloatUniform("dispv", lens.dispersion * bend, lens.dispersionTangent * bend)
        // Only the share after the bend runs; the share before it is under a pixel at phone densities.
        rs.setFloatUniform("post", lens.blurSigma * sqrt(lens.postBlurShare) * d, lens.bandSplitDrop)
        val t = lens.tone
        rs.setFloatUniform("toneA", t[0], t[1], t[2], t[3])
        rs.setFloatUniform("toneB", t[4], t[5], t[6], t[7])
        rs.setFloatUniform("tone8", t[8])
        rs.setFloatUniform("dimAmt", lens.dim)
        rs.setFloatUniform("rimp", lens.rimMix * bend, lens.rimWidth * d, lens.rimCut * d, lens.rimSide * bend)
        rs.setFloatUniform("vert", lens.vertical)
    }

    /** The tabs' copy in the same window and lens; the lens size is all that moves. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun applyIosLensInkUniforms(rs: RuntimeShader, density: Float, winW: Int, winH: Int, halfW: Float, halfH: Float) {
        val d = density
        rs.setFloatUniform("size", winW.toFloat(), winH.toFloat())
        rs.setFloatUniform("lens", winW / 2f, winH / 2f, halfW, halfH)
        rs.setFloatUniform(
            "prof",
            IosLensRecipe.INK_DECAY * d,
            IosLensRecipe.INK_BAND * d,
            IosLensRecipe.INK_STRENGTH,
            IosLensRecipe.INK_DISPERSION,
        )
        rs.setFloatUniform("rb0", IosLensRecipe.INK_RIM_BLUR * d)
        rs.setFloatUniform("aa", INK_EDGE_DP * d)
    }

    /** The tab copy's anti-aliased edge, in points as the library's copy program measures it; the lens's is in pixels. */
    private const val INK_EDGE_DP = 0.4f

    /** The tab row in the pane's own pixels: the pill, the glow, the hole and the selected cell from [row], the vibrancy from [ios]. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun applyIosRowUniforms(rs: RuntimeShader, ios: IosRecipe, row: IosRow, w: Int, h: Int, density: Float) {
        rs.setFloatUniform("size", w.toFloat(), h.toFloat())
        val p = row.pill
        rs.setFloatUniform("pill", p.left, p.top, p.right, p.bottom)
        rs.setFloatUniform("pillAmt", row.pillAmount.coerceIn(0f, 1f))
        rs.setFloatUniform("pillTone", ios.pillScale, ios.pillGamma, ios.pillLift)
        rs.setFloatUniform("glow", row.glowX, row.glowY, IosRow.GLOW_SIGMA_DP * density, row.glowOpacity.coerceIn(0f, 1f))
        val o = row.hole
        if (row.holeShown) {
            rs.setFloatUniform("hole", o.left, o.top, o.right, o.bottom)
        } else {
            rs.setFloatUniform("hole", -FAR, -FAR, -FAR, -FAR)
        }
        val s = row.selected
        rs.setFloatUniform("sel", s.left, s.top, s.right, s.bottom)
        val ic = row.restIcon
        val lc = row.restLabel
        val parked = row.parked && ic != 0 && lc != 0
        rs.setFloatUniform("park", red(ic), green(ic), blue(ic), if (parked) 1f else 0f)
        rs.setFloatUniform("parkLabel", red(lc), green(lc), blue(lc), row.labelTop)
        rs.setFloatUniform("vibL", ios.labelGain, ios.labelReference, ios.labelChroma)
        rs.setFloatUniform("vibT", ios.tintGain, ios.tintReference)
        rs.setFloatUniform("aa", ROW_EDGE_PX)
    }

    private fun red(c: Int): Float = ((c ushr 16) and 0xFF) / 255f

    private fun green(c: Int): Float = ((c ushr 8) and 0xFF) / 255f

    private fun blue(c: Int): Float = (c and 0xFF) / 255f

    /** The pill's and the hole's anti-aliased edge, as the lens's. */
    private const val ROW_EDGE_PX = 0.75f

    /** A hole this far off the pane leaves every glyph in place. */
    private const val FAR = 100_000f

    /** The iOS bar's tone knots under the bar's light; main thread only, like every uniform push. */
    private val iosTone = FloatArray(9)

    /** Push one surface's light uniforms; the gains are parameters because writing them into params would rebuild the refraction chain every frame. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun applyLightUniforms(
        rs: RuntimeShader,
        params: GlassParams,
        w: Int,
        h: Int,
        specStrength: Float = params.specStrength,
        fresnelStrength: Float = params.fresnelStrength,
        density: Float = 1f,
        tintScale: Float = 1f,
        light1X: Float = params.lightX,
        light1Y: Float = params.lightY,
        light2X: Float = params.light2X,
        light2Y: Float = params.light2Y,
        pressX: Float = 0f,
        pressY: Float = 0f,
        pressAmp: Float = 0f,
        pressRadiusPx: Float = 0f,
    ) {
        // Always full resolution: this pass draws the rim, which the cost saving must not soften.
        setGeometry(rs, params, w, h, 1f)
        val c = params.tintColor
        rs.setFloatUniform(
            "tint",
            ((c shr 16) and 0xFF) / 255f,
            ((c shr 8) and 0xFF) / 255f,
            (c and 0xFF) / 255f,
            // A parameter like the two strengths, never a params write.
            ((c ushr 24) and 0xFF) / 255f * tintScale.coerceIn(0f, 1f),
        )
        rs.setFloatUniform("specStrength", specStrength)
        rs.setFloatUniform("specPower", params.specPower)
        rs.setFloatUniform("specPower2", params.specPower2)
        rs.setFloatUniform("light1", light1X, light1Y)
        rs.setFloatUniform("light2", light2X, light2Y)
        rs.setFloatUniform("fresnelStrength", fresnelStrength)
        rs.setFloatUniform("fresnelPower", params.fresnelPower)
        rs.setFloatUniform("innerShadow", params.innerShadow)
        rs.setFloatUniform("sheenStrength", params.sheenStrength)
        rs.setFloatUniform("sheenPower", params.sheenPower)
        rs.setFloatUniform("light3", params.light3X, params.light3Y)
        rs.setFloatUniform("microAmp", params.microAmp)
        // dp to px here, the one non-px length; density defaults to 1 so a Context-less caller is honest.
        rs.setFloatUniform("microScale", (params.microScaleDp * density).coerceAtLeast(1f))
        rs.setFloatUniform("pressPos", pressX, pressY)
        rs.setFloatUniform("pressAmp", pressAmp)
        rs.setFloatUniform("pressR", pressRadiusPx)
        rs.setFloatUniform("edgeShadow", params.edgeShadow)
    }

    /** Both uniform sets plus the dim, through the same two functions, so a bubble cannot drift from a pane. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun applyBubbleUniforms(
        rs: RuntimeShader,
        params: GlassParams,
        w: Int,
        h: Int,
        density: Float,
        dim: Float,
        sharpDim: Float,
        detail: Float,
        useField: Float,
        fieldRange: Float,
    ) {
        applyRefractUniforms(rs, params, w, h, 1f, dim)
        applyLightUniforms(rs, params, w, h, density = density)
        // Per draw, not from params: a bubble with no sharp source pushes zero, or the aliased child would darken its rim.
        rs.setFloatUniform("detail", detail.coerceIn(0f, 1f))
        rs.setFloatUniform("sharpDim", sharpDim.coerceIn(0f, 1f))
        rs.setFloatUniform("useField", useField)
        rs.setFloatUniform("fieldRange", fieldRange)
    }
}
