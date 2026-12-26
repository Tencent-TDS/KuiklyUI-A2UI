/*
 * Tencent is pleased to support the open source community by making KuiklyUI
 * available.
 * Copyright (C) 2025 Tencent. All rights reserved.
 * Licensed under the License of KuiklyUI;
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://github.com/Tencent-TDS/KuiklyUI-A2UI/blob/main/LICENSE
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.tencent.kuikly.a2ui.dsl

import com.tencent.kuikly.core.layout.FlexAlign
import com.tencent.kuikly.core.layout.StyleSpace
import com.tencent.kuikly.core.pager.IPagerLayoutEventObserver
import com.tencent.kuikly.core.views.ImageView
import com.tencent.kuikly.core.views.AudioView
import com.tencent.kuikly.core.views.AudioPlayControl
import com.tencent.kuikly.core.views.VideoView
import com.tencent.kuikly.core.views.VideoPlayControl

import com.tencent.kuikly.a2ui.dsl.A2UIRenderValues.toFloat
import com.tencent.kuikly.a2ui.dsl.A2UIRenderValues.toColor

@Suppress("DEPRECATION")
internal class A2UIMediaRenderer(private val registry: A2UIViewRegistry, private val layout: A2UILayoutEffects) {
    private class ImageSizingState(val tag: Int, val view: ImageView) {
        var props: Map<String, Any?> = emptyMap()
        var version = 0
        var aspectRatio: Float? = null
        var observer: IPagerLayoutEventObserver? = null
    }

    private val imageSizing = mutableMapOf<Int, ImageSizingState>()

    fun remove(tag: Int) {
        val state = imageSizing.remove(tag) ?: return
        state.version++
        state.observer?.let { state.view.getPager().removePagerLayoutEventObserver(it) }
    }
    /**
     * Apply image-specific properties to an ImageView.
     */
    fun applyImageProps(view: ImageView, props: Map<String, Any?>) {
        view.attr {
            props["src"]?.let { src(it.toString()) }
            // A2UI `Image.description` is the accessibility text (equivalent to HTML
            // <img alt>). The mapper emits it under `__accessibility`; the adapter's
            // generic prop loop has already flattened any DynamicString (path/reference/
            // function-call) form into a plain String via resolveValue. Empty strings
            // (which resolveValue also returns for a not-yet-resolved PathBinding) are
            // skipped so we don't overwrite a previously set value with "" on data-model
            // updates during initial paint. Kuikly's `accessibility(...)` maps to
            // Android contentDescription and iOS accessibilityLabel.
            (props["__accessibility"] as? String)?.takeIf { it.isNotEmpty() }?.let {
                accessibility(it)
            }
            // Read "resizeMode" — this is the key emitted by A2UIComponentMapper.mapImageProp
            // ("fit" -> "resizeMode") and also written directly by A2UIProtocolAdapter for
            // variant sizing (mediumFeature/largeFeature/header). Kept aligned with
            // applyVideoProps which also reads "resizeMode". (Historically this branch read
            // "resize" and silently no-op'd for all JSON-driven fit values.)
            props["resizeMode"]?.let {
                val fit = it.toString().lowercase()
                when (fit) {
                    "cover" -> resizeCover()
                    "contain" -> resizeContain()
                    "stretch", "fill" -> resizeStretch()
                    "none", "center", "scaledown", "scale-down" -> resizeContain()
                }
                if (supportsA2UIWebHostProperties) {
                    "a2uiObjectFit" with when (fit) {
                        "stretch" -> "fill"
                        "center" -> "none"
                        "scaledown" -> "scale-down"
                        else -> fit
                    }
                }
            }
            if (supportsA2UIWebHostProperties) props["__accessibility"]?.let { "a2uiImageDescription" with it.toString() }
            props["placeholder"]?.let { "placeholder" with it.toString() }
            props["placeholderSrc"]?.let { "placeholder" with it.toString() }
            props["blurRadius"]?.let { blurRadius(toFloat(it)) }
            props["tintColor"]?.let { tintColor(toColor(it)) }
            props["capInsets"]?.let { insets ->
                if (insets is Map<*, *>) {
                    val top = toFloat(insets["top"])
                    val left = toFloat(insets["left"])
                    val bottom = toFloat(insets["bottom"])
                    val right = toFloat(insets["right"])
                    capInsets(top, left, bottom, right)
                }
            }
            props["maskLinearGradient"]?.let { mask ->
                if (mask is Map<*, *>) {
                    // Pass as raw prop string for native layer to parse
                    "maskLinearGradient" with mask.toString()
                }
            }
        }

        configureImageSizing(view, props)
    }

    private fun configureImageSizing(view: ImageView, props: Map<String, Any?>) {
        val tag = registry.getTag(view) ?: return
        val previous = imageSizing[tag]
        if (previous != null && previous.view !== view) remove(tag)
        val state = imageSizing.getOrPut(tag) { ImageSizingState(tag, view) }
        if (state.props["src"] != props["src"]) state.aspectRatio = null
        state.props = props.toMap()
        val version = ++state.version
        if (state.observer == null) {
            val observer = object : IPagerLayoutEventObserver {
                override fun onPagerWillCalculateLayoutFinish() {}
                override fun onPagerCalculateLayoutFinish() {
                    if (isCurrent(state)) applyImageGeometry(state)
                }
                override fun onPagerDidLayout() {}
            }
            state.observer = observer
            view.getPager().addPagerLayoutEventObserver(observer)
        }
        view.event {
            loadResolution { params ->
                if (!isCurrent(state) || state.version != version || params.width <= 0 || params.height <= 0) return@loadResolution
                state.aspectRatio = params.height.toFloat() / params.width.toFloat()
                if (applyImageGeometry(state)) layout.performLayout()
            }
        }
        applyImageGeometry(state)
    }

    private fun isCurrent(state: ImageSizingState): Boolean =
        imageSizing[state.tag] === state && registry.getView(state.tag) === state.view && state.view.flexNode.parent != null

    private fun applyImageGeometry(state: ImageSizingState): Boolean {
        val ratio = state.aspectRatio?.takeIf { it.isFinite() && it > 0f } ?: return false
        val view = state.view
        val node = view.flexNode
        val props = state.props
        val explicitKeys = props["__explicitStyleKeys"] as? Set<*>
        val automatic = props["__featureAutoSizeMaxHeightDp"] != null
        val fixedWidth = (explicitKeys?.contains("width") == true || !automatic) && props["width"] != null
        val fixedHeight = (explicitKeys?.contains("height") == true || !automatic) && props["height"] != null
        val positionedWidth = props["positionType"] == "absolute" && props["left"] != null && props["right"] != null
        val positionedHeight = props["positionType"] == "absolute" && props["top"] != null && props["bottom"] != null
        val preserveWidth = fixedWidth || positionedWidth
        val preserveHeight = fixedHeight || positionedHeight
        if (preserveWidth && preserveHeight) return false
        val availableWidth = computeParentAvailableWidthDp(view)
        val maxWidth = finiteSize(props["__featureAutoSizeMaxWidthDp"])
        val maxHeight = finiteSize(props["__featureAutoSizeMaxHeightDp"])
        val header = props["__featureAutoSizeHeader"] == true && !preserveHeight
        val resolvedWidth = (finiteSize(node.styleWidth) ?: finiteSize(node.layoutFrame.width))?.let {
            constrainSize(it, props["minWidth"], props["maxWidth"])
        }
        val resolvedHeight = (finiteSize(node.styleHeight) ?: finiteSize(node.layoutFrame.height))?.let {
            constrainSize(it, props["minHeight"], props["maxHeight"])
        }
        val width = when {
            preserveWidth -> resolvedWidth
            preserveHeight -> resolvedHeight?.div(ratio)
            else -> availableWidth ?: maxWidth ?: maxHeight?.div(ratio)
        } ?: return false
        var targetWidth = width
        if (!preserveWidth) {
            availableWidth?.let { targetWidth = minOf(targetWidth, it) }
            if (!header) maxWidth?.let { targetWidth = minOf(targetWidth, it) }
            targetWidth = constrainSize(targetWidth, props["minWidth"], props["maxWidth"])
        }
        var targetHeight = if (preserveHeight) resolvedHeight ?: return false else targetWidth * ratio
        if (!preserveHeight) {
            maxHeight?.let { targetHeight = minOf(targetHeight, it) }
            targetHeight = constrainSize(targetHeight, props["minHeight"], props["maxHeight"])
        }
        if (!targetWidth.isFinite() || !targetHeight.isFinite()) return false
        var changed = false
        if (!preserveWidth && header && node.styleWidth.isFinite()) {
            node.styleWidth = Float.NaN
            changed = true
        }
        if (!preserveWidth && !header && node.styleWidth != targetWidth) {
            node.styleWidth = targetWidth
            changed = true
        }
        if (!preserveHeight && node.styleHeight != targetHeight) {
            node.styleHeight = targetHeight
            changed = true
        }
        if (!preserveWidth && !preserveHeight && automatic && "alignSelf" !in explicitKeys.orEmpty()) {
            val alignment = if (header) FlexAlign.STRETCH else if (maxWidth != null) FlexAlign.CENTER else FlexAlign.AUTO
            if (node.alignSelf != alignment) {
                view.attr { alignSelf(alignment) }
                changed = true
            }
        }
        return changed
    }

    private fun finiteSize(value: Any?): Float? = (value as? Number)?.toFloat()?.takeIf { it.isFinite() && it >= 0f }

    private fun constrainSize(size: Float, min: Any?, max: Any?): Float {
        val lower = finiteSize(min) ?: 0f
        val upper = finiteSize(max) ?: Float.POSITIVE_INFINITY
        return maxOf(lower, minOf(size, upper))
    }

    private fun computeParentAvailableWidthDp(view: ImageView): Float? {
        val parentNode = view.flexNode.parent ?: return null
        val parentWidth = parentNode.layoutFrame.width.takeIf { it.isFinite() && it > 0f }
            ?: parentNode.styleWidth.takeIf { it.isFinite() && it >= 0f }
            ?: parentNode.styleMaxWidth.takeIf { it == 0f } ?: return null
        val parentPaddingH = finiteSpace(parentNode.getPadding(StyleSpace.Type.LEFT)) +
            finiteSpace(parentNode.getPadding(StyleSpace.Type.RIGHT)) +
            finiteSpace(parentNode.getStyleBorderWithFallback(StyleSpace.Type.LEFT, StyleSpace.Type.ALL)) +
            finiteSpace(parentNode.getStyleBorderWithFallback(StyleSpace.Type.RIGHT, StyleSpace.Type.ALL))
        val selfMarginH = finiteSpace(view.flexNode.getMargin(StyleSpace.Type.LEFT)) +
            finiteSpace(view.flexNode.getMargin(StyleSpace.Type.RIGHT))
        return (parentWidth - parentPaddingH - selfMarginH).coerceAtLeast(0f)
    }

    private fun finiteSpace(value: Float): Float = value.takeIf { it.isFinite() } ?: 0f

    /**
     * Apply video-specific properties to a VideoView.
     *
     * The A2UI Video component carries a `url` (mapped to `src` by
     * A2UIComponentMapper). The native KRVideoView lazily creates the underlying
     * player via the host-registered krVideoViewAdapter once `src` is set and the
     * view has non-zero bounds (height comes from buildProps' default of 200dp).
     */
    fun applyVideoProps(view: VideoView, props: Map<String, Any?>) {
        view.attr {
            props["src"]?.let { src(it.toString()) }
            when (props["resizeMode"]?.toString()?.lowercase()) {
                "cover" -> resizeModeToCover()
                "contain" -> resizeModeToContain()
                "stretch", "fill" -> resizeModeToStretch()
                // Per A2UI guide: render full-width responsively; default to cover.
                else -> resizeModeToCover()
            }
            props["muted"]?.let {
                val isMuted = when (it) {
                    is Boolean -> it
                    is Number -> it.toInt() != 0
                    is String -> it == "true" || it == "1"
                    else -> false
                }
                muted(isMuted)
            }
            props["playControl"]?.let {
                when (it.toString().lowercase()) {
                    "play" -> playControl(VideoPlayControl.PLAY)
                    "pause" -> playControl(VideoPlayControl.PAUSE)
                    "stop" -> playControl(VideoPlayControl.STOP)
                }
            }
            props["rate"]?.let { rate(toFloat(it)) }
            // PR-9: v1.0 `posterUrl` — forward as a generic native prop so a
            // host-registered krVideoViewAdapter can pick it up via
            // setProp("posterUrl", ...). Hosts that don't consume it see no
            // behaviour change (setProp returns false; Kuikly drops it).
            props["posterUrl"]?.toString()?.let {
                "posterUrl" with it
            }
        }
    }

    /**
     * Apply audio-specific properties to an AudioView.
     *
     * The A2UI AudioPlayer component carries a `url` (mapped to `src` by
     * A2UIComponentMapper) and an optional `description` (rendered as a separate Text
     * above the player in buildComponentTree). The native KRAudioView lazily creates
     * the underlying player via the host-registered krAudioViewAdapter once `src` is
     * set and the view has non-zero bounds (height comes from buildProps' default).
     * Playback transport (play/pause/seek) is provided by the host adapter's native
     * controls; no playControl is auto-issued so the audio does not auto-play.
     */
    fun applyAudioProps(view: AudioView, props: Map<String, Any?>) {
        view.attr {
            props["src"]?.let { src(it.toString()) }
            if (supportsA2UIWebHostProperties) props["__mediaDescription"]?.let { "a2uiMediaDescription" with it.toString() }
            props["playControl"]?.let {
                when (it.toString().lowercase()) {
                    "play" -> playControl(AudioPlayControl.PLAY)
                    "pause" -> playControl(AudioPlayControl.PAUSE)
                    "stop" -> playControl(AudioPlayControl.STOP)
                }
            }
        }
    }
}
