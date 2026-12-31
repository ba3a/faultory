package com.faultory.core.effects

import com.badlogic.gdx.assets.loaders.FileHandleResolver
import com.faultory.core.content.JsonAsynchronousAssetLoader

class EffectCatalogAssetLoader(
    resolver: FileHandleResolver
) : JsonAsynchronousAssetLoader<EffectCatalog>(resolver, EffectCatalog.serializer())
