package com.faultory.core.screens.worldview

/**
 * Wraps another [RenderLayer] and only forwards its draw hooks while [element] is visible under
 * [visibility]. Never wrap the shop's `EntitySpriteLayer` with this - its `PlacedObjectRenderer` reads the
 * `drawnIds`/`drawnProductIds` that layer's `prepare` populates to suppress duplicate shape fallbacks, so
 * skipping `prepare` on a gated frame would make both layers draw the same entity twice.
 */
class GatedLayer<C : LayerContext>(
    private val delegate: RenderLayer<C>,
    private val element: ChromeElement,
    private val visibility: ChromeVisibility
) : RenderLayer<C> {
    private val isVisible: Boolean get() = visibility.isVisible(element)

    override fun prepare(ctx: C) {
        if (isVisible) delegate.prepare(ctx)
    }

    override fun drawFill(ctx: C) {
        if (isVisible) delegate.drawFill(ctx)
    }

    override fun drawSprite(ctx: C) {
        if (isVisible) delegate.drawSprite(ctx)
    }

    override fun drawLine(ctx: C) {
        if (isVisible) delegate.drawLine(ctx)
    }

    override fun drawText(ctx: C) {
        if (isVisible) delegate.drawText(ctx)
    }
}
