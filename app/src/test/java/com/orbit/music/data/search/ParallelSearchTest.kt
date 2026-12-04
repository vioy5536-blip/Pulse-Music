package com.orbit.music.data.search

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class ParallelSearchTest {
    @Test
    fun providerTimeoutReturnsOnlyItsOwnEmptyGroup() = runTest {
        val outcome = searchProvider(50L) {
            delay(1_000L)
            ProviderSearchOutcome(listOf("late"))
        }
        assertThat(outcome.items).isEmpty()
        assertThat(outcome.status).isEqualTo(ProviderSearchStatus.TIMEOUT)
    }

    @Test
    fun providerFailureReturnsOnlyItsOwnEmptyGroup() = runTest {
        val outcome = searchProvider<String>(1_000L) { throw IOException("unauthorized") }
        assertThat(outcome.items).isEmpty()
        assertThat(outcome.status).isEqualTo(ProviderSearchStatus.ERROR)
        assertThat(outcome.detail).isEqualTo("unauthorized")
    }
}
