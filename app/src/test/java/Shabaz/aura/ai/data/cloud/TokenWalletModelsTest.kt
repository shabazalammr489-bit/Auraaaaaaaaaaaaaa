package Shabaz.aura.ai.data.cloud

import org.junit.Assert.assertEquals
import org.junit.Test

class TokenWalletModelsTest {
    @Test
    fun uninitializedWalletDoesNotShowAnUnverifiedFreeBalance() {
        val wallet = TokenWallet()

        assertEquals(0L, wallet.freeRemaining)
        assertEquals(0L, wallet.totalAvailable())
    }
}
