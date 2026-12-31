package com.faultory.core.content

import com.badlogic.gdx.assets.loaders.FileHandleResolver

class VisitorCatalogAssetLoader(resolver: FileHandleResolver) :
    JsonAsynchronousAssetLoader<VisitorCatalog>(resolver, VisitorCatalog.serializer())
