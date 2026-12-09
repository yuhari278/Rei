package app.tunebox.core.stream

import app.tunebox.core.model.AudioQuality
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.Test

class StreamResolverChainTest {
    private class Fake(override val name: String, val result: () -> ResolvedStream?) : StreamResolver {
        var calls = 0
        override suspend fun resolve(videoId: String, quality: AudioQuality): ResolvedStream? {
            calls++
            return result()
        }
    }

    private val stream = ResolvedStream(url = "https://example.invalid/a", mimeType = "audio/mp4")

    @Test
    fun fallsBackWhenEarlierResolversFailOrReturnNothing() = runTest {
        val throwing = Fake("direct") { error("cut off") }
        val empty = Fake("empty") { null }
        val working = Fake("newpipe") { stream }
        val chain = StreamResolverChain(listOf(throwing, empty, working))

        val result = chain.resolve("abc")

        assertEquals("newpipe", result?.resolvedBy)
        assertEquals(stream.url, result?.url)
    }

    @Test
    fun stopsAtFirstSuccess() = runTest {
        val first = Fake("first") { stream }
        val second = Fake("second") { stream }

        StreamResolverChain(listOf(first, second)).resolve("abc")

        assertEquals(0, second.calls)
    }

    @Test
    fun throwsTheNetworkFailureWhenNoneWorks() = runTest {
        val timeout = SocketTimeoutException("timeout")
        val chain = StreamResolverChain(
            listOf(Fake("a") { null }, Fake("b") { throw IllegalStateException("wrapped", timeout) }),
        )
        val thrown = assertThrows(IOException::class.java) { runBlocking { chain.resolve("abc") } }
        assertSame(timeout, thrown.cause)
    }

    @Test
    fun returnsNullWhenAllFail() = runTest {
        val chain = StreamResolverChain(listOf(Fake("a") { null }, Fake("b") { error("x") }))
        assertNull(chain.resolve("abc"))
    }
}
