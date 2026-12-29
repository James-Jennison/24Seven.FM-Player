package com.codeframe78.twentyfourseven.player

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.SingletonImageLoader
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImageCacheTest {
    @Test
    fun downloadedPicturesAreNotWrittenToDisk() {
        assertNull(SingletonImageLoader.get(ApplicationProvider.getApplicationContext()).diskCache)
    }
}
