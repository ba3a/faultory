package com.faultory.core.factorymap

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.assets.AssetManager
import com.badlogic.gdx.assets.loaders.FileHandleResolver
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.utils.GdxRuntimeException
import com.faultory.core.assets.RequiredAssetFailure
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** What boot stops on: the failure is kept for the screen, not thrown and not swallowed. */
class BrokenFactoryMapTest {
    @Test
    fun `a missing map is kept as the boot failure`() = load(content = null) { assertNotNull(it.cause) }

    @Test
    fun `a broken map is kept as the boot failure`() = load(content = "{ not json") { assertNotNull(it.cause) }

    @Test
    fun `a good map leaves no failure`() = load(
        content = """{"grounds":{"x":0,"y":0,"width":1,"height":1},
            "camera":{"rest":{"x":0,"y":0,"width":1,"height":1},"limit":{"x":0,"y":0,"width":1,"height":1}}}"""
    ) { assertNull(it.cause) }

    @Test
    fun `another asset that fails still throws`() {
        assertFailsWith<GdxRuntimeException> {
            load(content = null, requiredName = "other.json") {}
        }
    }

    private fun load(content: String?, requiredName: String? = null, check: (RequiredAssetFailure) -> Unit) {
        val root: Path = createTempDirectory("faultory-factory-map")
        val previousApp = Gdx.app
        Gdx.app = Proxy.newProxyInstance(
            Application::class.java.classLoader,
            arrayOf(Application::class.java)
        ) { _, _, _ -> null } as Application
        // The stock resolvers go through Gdx.files, which no application has set here.
        val resolver = FileHandleResolver { FileHandle(File(it)) }
        val assetManager = AssetManager(resolver)
        try {
            val file = root.resolve("factory-map.json")
            content?.let(file::writeText)
            val path = file.toAbsolutePath().toString().replace('\\', '/')
            val failure = RequiredAssetFailure(requiredName ?: path)
            assetManager.setErrorListener(failure)
            assetManager.setLoader(FactoryMap::class.java, FactoryMapAssetLoader(resolver))
            assetManager.load(path, FactoryMap::class.java)
            assetManager.finishLoading()
            check(failure)
        } finally {
            assetManager.dispose()
            Gdx.app = previousApp
            root.toFile().deleteRecursively()
        }
    }
}
