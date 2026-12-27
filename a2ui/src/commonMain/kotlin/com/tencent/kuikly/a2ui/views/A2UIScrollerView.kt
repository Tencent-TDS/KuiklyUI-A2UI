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

package com.tencent.kuikly.a2ui.views

import com.tencent.kuikly.core.layout.FlexDirection
import com.tencent.kuikly.core.layout.FlexLayout
import com.tencent.kuikly.core.layout.StyleSpace
import com.tencent.kuikly.core.layout.undefined
import com.tencent.kuikly.core.pager.IPagerLayoutEventObserver
import com.tencent.kuikly.core.views.ScrollerAttr
import com.tencent.kuikly.core.views.ScrollerEvent
import com.tencent.kuikly.core.views.ScrollerView
import com.tencent.kuikly.core.views.KRNestedScrollMode

/**
 * A2UIScrollerView - A ScrollerView subclass tailored for A2UI's content-driven layout.
 *
 * Problem: ScrollerView's contentView uses absolutePosition which means it does NOT
 * contribute to ScrollerView's intrinsic size calculation. In A2UI's content-driven
 * layout (where Card height is determined by children), this causes ScrollerView's
 * height to collapse to 0, making all content invisible.
 *
 * Solution: After contentView completes layout, backfill ScrollerView's cross-axis
 * dimension with contentView's actual size. This allows:
 * - Horizontal List: ScrollerView height = contentView height (determined by tallest child)
 * - Vertical List: ScrollerView height = contentView height (all items visible; scrolling
 *   kicks in only when an ancestor constrains the ScrollerView's height)
 *
 * The main-axis dimension is left unconstrained so contentView can grow beyond
 * ScrollerView's bounds, enabling native scrolling via KRScrollView's contentSize sync.
 */
internal open class A2UIScrollerView : ScrollerView<ScrollerAttr, ScrollerEvent>(), IPagerLayoutEventObserver {

    override fun viewName(): String =
        if (getPager().pageData.isAndroid) "A2UIListScrollView" else super.viewName()

    private var contentDirection: FlexDirection? = null
    private var measuredContent: Any? = null
    private var automaticHeight: Float? = null
    private var allocatedViewportHeight: Float? = null
    private var viewportProps: Map<String, Any?>? = null
    private var requestedScrollEnabled: Boolean? = null

    internal fun setAllocatedViewportHeight(height: Float?) {
        allocatedViewportHeight = height?.takeIf { it.isFinite() && it >= 0f }
        if (allocatedViewportHeight != null) automaticHeight = null
    }

    internal fun updateViewportConstraints(props: Map<String, Any?>) {
        viewportProps = props.toMap()
    }

    internal fun setRequestedScrollEnabled(enable: Boolean) {
        requestedScrollEnabled = enable
    }

    override fun onPagerWillCalculateLayoutFinish() {}

    /**
     * Called after every full layout pass of the host Pager.
     *
     * Why we do everything here instead of using `layoutFrameDidChangedCallback`:
     * In DSL embed mode the timing of `ScrollerContentView.createFlexNode()` is
     * AFTER our `addChild` returns, so any callback we register on
     * `contentView.flexNode.layoutFrameDidChangedCallback` gets overwritten by the
     * default callback later. Using the pager-level observer avoids this race
     * entirely - it fires once per completed calculateLayout() and always sees the
     * up-to-date `contentView.flexNode.layoutFrame`.
     */
    override fun onPagerCalculateLayoutFinish() {
        // 1) First-time init: remove the cross-axis absolute constraint on contentView
        //    so that contentView.flexNode can grow to fit its children (content-driven).
        ensureContentViewConstraintInited()

        // 2) Backfill ScrollerView's cross-axis dimension from contentView's actual size.
        //    If styleHeight changes, this markDirty()s our node and the while-loop in
        //    Pager.layoutIfNeed() will run another pass before the observer fires again.
        backfillCrossAxisSize()
        updateScrollParticipation()
    }

    override fun onPagerDidLayout() {}

    override fun didInit() {
        if (requestedScrollEnabled == null) {
            requestedScrollEnabled = getViewAttr().getProp("scrollEnabled") != 0
        }
        if (getViewAttr().getProp("scrollWithParent") == null) {
            attr { scrollWithParent(true) }
        }
        if (getViewAttr().getProp("nestedScroll") == null) {
            attr { nestedScroll(KRNestedScrollMode.SELF_FIRST, KRNestedScrollMode.SELF_FIRST) }
        }
        super.didInit()
        getPager().addPagerLayoutEventObserver(this)
    }

    override fun willRemoveFromParentView() {
        getPager().removePagerLayoutEventObserver(this)
        super.willRemoveFromParentView()
    }

    internal fun updateScrollParticipation() {
        if (!getPager().pageData.isAndroid) return
        val cv = contentView ?: return
        val horizontal = isHorizontal(this)
        val contentSize = if (horizontal) cv.flexNode.layoutFrame.width else cv.flexNode.layoutFrame.height
        val viewportSize = if (horizontal) flexNode.layoutFrame.width else flexNode.layoutFrame.height
        if (!contentSize.isFinite() || !viewportSize.isFinite() || contentSize < 0f || viewportSize <= 0f) return
        var ancestor = parent
        var sameAxisScroller = false
        while (ancestor != null) {
            if (ancestor is ScrollerView<*, *> && isHorizontal(ancestor) == horizontal &&
                ancestor.getViewAttr().getProp("scrollEnabled") != 0) {
                sameAxisScroller = true
                break
            }
            ancestor = ancestor.parent
        }
        val canHandOff = getViewAttr().getProp("scrollWithParent") != 0
        val yieldToParent = sameAxisScroller && canHandOff && contentSize <= viewportSize + 0.5f
        val enabled = requestedScrollEnabled != false && !yieldToParent
        if (getViewAttr().getProp("scrollEnabled") != if (enabled) 1 else 0) {
            attr { scrollEnable(enabled) }
        }
    }

    private fun isHorizontal(view: ScrollerView<*, *>): Boolean =
        view.flexNode.flexDirection == FlexDirection.ROW || view.flexNode.flexDirection == FlexDirection.ROW_REVERSE

    private fun ensureContentViewConstraintInited() {
        val cv = contentView ?: return
        val direction = flexNode.flexDirection
        if (contentDirection == direction && measuredContent === cv) return
        contentDirection = direction
        measuredContent = cv
        cv.flexNode.setStylePosition(FlexLayout.PositionType.POSITION_BOTTOM, Float.undefined)
        cv.flexNode.setStylePosition(FlexLayout.PositionType.POSITION_RIGHT, Float.undefined)
        cv.flexNode.styleWidth = Float.undefined
        cv.flexNode.styleHeight = Float.undefined
        cv.flexNode.flexDirection = direction
    }

    private fun backfillCrossAxisSize() {
        val cv = contentView ?: return
        val horizontal = isHorizontal(this)
        val width = flexNode.layoutFrame.width
        if (!horizontal && width.isFinite() && width >= 0f) {
            val innerWidth = (width - padding(StyleSpace.Type.LEFT, StyleSpace.Type.RIGHT)).coerceAtLeast(0f)
            if (cv.flexNode.styleWidth != innerWidth) cv.flexNode.styleWidth = innerWidth
        }
        val contentHeight = cv.flexNode.layoutFrame.height
        if (!contentHeight.isFinite() || contentHeight < 0f) return
        val props = viewportProps
        val explicitKeys = props?.get("__explicitStyleKeys") as? Set<*>
        val explicitHeight = if (props != null) (explicitKeys?.contains("height") ?: true) && props["height"] != null
            else flexNode.styleHeight.isFinite() && flexNode.styleHeight != automaticHeight
        if (explicitHeight || allocatedViewportHeight != null) {
            automaticHeight = null
            return
        }
        val parentBudget = parentViewportHeight()
        val allocated = (props?.get("flex") as? Number)?.toFloat()?.let { it.isFinite() && it > 0f } == true &&
            flexNode.parent?.flexDirection in setOf(FlexDirection.COLUMN, FlexDirection.COLUMN_REVERSE) && parentBudget != null
        if (allocated) {
            if (automaticHeight != null && flexNode.styleHeight == automaticHeight) flexNode.styleHeight = Float.undefined
            automaticHeight = null
            return
        }
        val naturalHeight = contentHeight + padding(StyleSpace.Type.TOP, StyleSpace.Type.BOTTOM)
        val lower = flexNode.styleMinHeight.takeIf { it.isFinite() && it >= 0f } ?: 0f
        val upper = flexNode.styleMaxHeight.takeIf { it.isFinite() && it >= 0f } ?: Float.POSITIVE_INFINITY
        val targetHeight = maxOf(lower, minOf(naturalHeight, upper, parentBudget ?: Float.POSITIVE_INFINITY))
        if (flexNode.styleHeight != targetHeight) flexNode.styleHeight = targetHeight
        automaticHeight = targetHeight
    }

    private fun parentViewportHeight(): Float? {
        var node = flexNode.parent ?: return null
        var inset = finiteSpace(flexNode.getMargin(StyleSpace.Type.TOP)) + finiteSpace(flexNode.getMargin(StyleSpace.Type.BOTTOM))
        while (true) {
            inset += finiteSpace(node.getPadding(StyleSpace.Type.TOP)) + finiteSpace(node.getPadding(StyleSpace.Type.BOTTOM)) +
                finiteSpace(node.getStyleBorderWithFallback(StyleSpace.Type.TOP, StyleSpace.Type.ALL)) +
                finiteSpace(node.getStyleBorderWithFallback(StyleSpace.Type.BOTTOM, StyleSpace.Type.ALL))
            val height = node.styleHeight.takeIf { it.isFinite() && it >= 0f }
                ?: node.styleMaxHeight.takeIf { it.isFinite() && it >= 0f }
            if (height != null) return (height - inset).coerceAtLeast(0f)
            inset += finiteSpace(node.getMargin(StyleSpace.Type.TOP)) + finiteSpace(node.getMargin(StyleSpace.Type.BOTTOM))
            node = node.parent ?: return null
        }
    }

    private fun padding(first: StyleSpace.Type, second: StyleSpace.Type): Float =
        finiteSpace(flexNode.getPadding(first)) + finiteSpace(flexNode.getPadding(second)) +
            finiteSpace(flexNode.getStyleBorderWithFallback(first, StyleSpace.Type.ALL)) +
            finiteSpace(flexNode.getStyleBorderWithFallback(second, StyleSpace.Type.ALL))

    private fun finiteSpace(value: Float): Float = value.takeIf { it.isFinite() } ?: 0f

    // Note: no override of addChild any more. Constraint init and backfill are both
    // done inside onPagerCalculateLayoutFinish, so we don't care about the ordering
    // between `initScrollerContentComponentIfNeed()` and `ScrollerContentView.createFlexNode()`.
}
