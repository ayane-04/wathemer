// Where the store's pictures and previews come from; a debug preview supplies its own so no render reaches the network.
package com.wathemer.app.settings.pages

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.staticCompositionLocalOf
import com.wathemer.app.store.StoreAsset
import com.wathemer.app.store.StoreImages
import com.wathemer.app.store.StorePreview
import com.wathemer.app.store.StoreTheme
import java.io.File

internal interface StoreSource {
    fun cachedImage(asset: StoreAsset, width: Int): Bitmap?

    suspend fun image(context: Context, asset: StoreAsset, width: Int, height: Int): Bitmap?

    fun preview(context: Context, theme: StoreTheme): StorePreview.Ready?

    /** The verified file of [asset], or null; blocks on the network, so call it off the main thread. */
    fun file(context: Context, asset: StoreAsset): File?
}

private object LiveStoreSource : StoreSource {
    override fun cachedImage(asset: StoreAsset, width: Int): Bitmap? = StoreImages.cached(asset, width)

    override suspend fun image(context: Context, asset: StoreAsset, width: Int, height: Int): Bitmap? =
        StoreImages.load(context, asset, width, height)

    override fun preview(context: Context, theme: StoreTheme): StorePreview.Ready? = StorePreview.load(context, theme)

    override fun file(context: Context, asset: StoreAsset): File? = StoreImages.file(context, asset)
}

internal val LocalStoreSource = staticCompositionLocalOf<StoreSource> { LiveStoreSource }
