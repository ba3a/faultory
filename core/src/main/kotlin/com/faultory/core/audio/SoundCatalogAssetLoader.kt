package com.faultory.core.audio

import com.badlogic.gdx.assets.loaders.FileHandleResolver
import com.faultory.core.content.JsonAsynchronousAssetLoader

class SoundCatalogAssetLoader(
    resolver: FileHandleResolver
) : JsonAsynchronousAssetLoader<SoundCatalog>(resolver, SoundCatalog.serializer())
