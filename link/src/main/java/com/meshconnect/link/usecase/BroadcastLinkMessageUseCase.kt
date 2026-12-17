package com.meshconnect.link.usecase

import com.meshconnect.link.EventEmitter
import com.meshconnect.link.converter.JsonConverter

internal class BroadcastLinkMessageUseCase(
    private val jsonConverter: JsonConverter,
    private val filterLinkMessage: FilterLinkMessage,
    private val eventEmitter: EventEmitter,
) {
    suspend fun launch(json: String) {
        val map = filterLinkMessage.filter(jsonConverter.toMap(json))
        if (map != null) eventEmitter.emit(map)
    }
}

internal object FilterLinkMessage {
    // Renames kept for backward compatibility. Hosts have long received these messages on
    // LinkEvents as integrationConnected and transferCompleted, and may read their fields
    // (accountTokens, txId, fromAddress, toAddress, ...). Removing a rename is a breaking change.
    private val typesMap =
        mapOf(
            "brokerageAccountAccessToken" to "integrationConnected",
            "transferFinished" to "transferCompleted",
        )

    // Don't add integrationConnected or transferCompleted here. Link sends its own funnel events
    // with those names, and hosts already get both events from the renames in `typesMap`, so
    // allowing them would deliver each event twice.
    private val types =
        listOf(
            "pageLoaded",
            "integrationConnectionError",
            "integrationSelected",
            "credentialsEntered",
            "transferStarted",
            "transferExecuted",
            "transferInitiated",
            "transferPreviewed",
            "transferPreviewError",
            "transferExecutionError",
            "transferNoEligibleAssets",
            "walletMessageSigned",
            "defiWalletError",
            "paypalComplianceDeclined",
            "verifyDonePage",
            "verifyWalletRejected",
            "integrationMfaRequired",
            "integrationMfaEntered",
            "integrationOAuthStarted",
            "integrationAccountSelectionRequired",
            "transferAmountEntered",
            "transferMfaRequired",
            "transferMfaEntered",
            "transferKycRequired",
            "connectionDeclined",
            "transferConfigureError",
            "transferAssetSelected",
            "transferNetworkSelected",
            "connectionUnavailable",
            "transferDeclined",
            "legalTermsViewed",
            "seeWhatHappenedClicked",
            "executeFundingStep",
            "fundingOptionsUpdated",
            "fundingOptionsViewed",
            "gasIncreaseWarning",
            "linkTransferQRGenerated",
            "methodSelected",
            "homePageLoaded",
            "withdrawalRequested",
        )

    fun filter(map: Map<String, *>): Map<String, *>? {
        val type = map["type"]
        val typeChange = typesMap[type]
        return when {
            typeChange != null -> map + ("type" to typeChange)
            types.contains(type) -> map
            else -> null
        }
    }
}
