package com.core.live2d

import com.core.avatar.AvatarEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class Live2DAvatarProviderTest {

    @Test
    fun `exposes live2d engine identity and asset prefix`() {
        val provider = Live2DAvatarProvider()
        assertEquals(AvatarEngine.LIVE2D, provider.engine)
        assertEquals("/live2d/", provider.urlPathPrefix)
        assertEquals("live2d", provider.assetRootDir)
    }
}
