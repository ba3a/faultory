package com.faultory.core.factorymap

import com.badlogic.gdx.assets.loaders.FileHandleResolver
import com.faultory.core.content.JsonAsynchronousAssetLoader

class FactoryMapAssetLoader(resolver: FileHandleResolver) :
    JsonAsynchronousAssetLoader<FactoryMap>(resolver, FactoryMap.serializer())
