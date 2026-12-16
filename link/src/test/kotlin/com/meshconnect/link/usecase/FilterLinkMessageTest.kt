package com.meshconnect.link.usecase

import com.meshconnect.link.randomString
import org.amshove.kluent.shouldBeNull
import org.amshove.kluent.shouldContainSame
import org.amshove.kluent.shouldNotBeNull
import org.junit.Test

class FilterLinkMessageTest {
    private val filterLinkMessage = FilterLinkMessage

    @Test
    fun `filter link message`() {
        verifyTypeReplaced("brokerageAccountAccessToken", "integrationConnected")
        verifyTypeNotExist("delayedAuthentication")
        verifyTypeReplaced("transferFinished", "transferCompleted")
        verifyTypeReplaced("integrationConnected", "integrationWasConnected")
        verifyTypeNotExist("loaded")
        verifyTypeExists("pageLoaded")
        verifyTypeReplaced("transferCompleted", "transferWasCompleted")
        verifyTypeExists("integrationConnectionError")
        verifyTypeExists("integrationSelected")
        verifyTypeExists("credentialsEntered")
        verifyTypeExists("transferStarted")
        verifyTypeExists("transferPreviewed")
        verifyTypeExists("transferPreviewError")
        verifyTypeExists("transferExecutionError")
        verifyTypeExists("walletMessageSigned")
        verifyTypeExists("defiWalletError")
        verifyTypeExists("paypalComplianceDeclined")
        verifyTypeExists("verifyWalletRejected")
        verifyTypeExists("verifyDonePage")
        verifyTypeExists("transferMfaEntered")
        verifyTypeExists("homePageLoaded")
        verifyTypeExists("withdrawalRequested")
        verifyTypeNotExist(randomString)
        verifyTypeNotExist("")
    }

    private fun verifyTypeReplaced(
        original: String,
        expected: String,
    ) {
        filterLinkMessage.filter(mapOfType(original))
            .shouldNotBeNull()
            .shouldContainSame(mapOfType(expected))
    }

    private fun verifyTypeExists(type: String) {
        filterLinkMessage.filter(mapOfType(type))
            .shouldNotBeNull()
            .shouldContainSame(mapOfType(type))
    }

    private fun verifyTypeNotExist(type: String) {
        filterLinkMessage.filter(mapOfType(type))
            .shouldBeNull()
    }

    private fun mapOfType(type: String) = mapOf("type" to type)
}
