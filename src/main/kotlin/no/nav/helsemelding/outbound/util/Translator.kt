package no.nav.helsemelding.outbound.util

import arrow.core.raise.nullable
import no.nav.helsemelding.ediadapter.model.v3.AppRecError
import no.nav.helsemelding.ediadapter.model.v3.ApprecInfo
import no.nav.helsemelding.ediadapter.model.v3.DeliveryState
import no.nav.helsemelding.ediadapter.model.v3.MetadataForMessageApprecInfoUpdated
import no.nav.helsemelding.ediadapter.model.v3.StatusInfo
import no.nav.helsemelding.outbound.model.AppRecErrorMessage
import no.nav.helsemelding.outbound.model.AppRecPayload
import no.nav.helsemelding.outbound.model.AppRecStatus
import no.nav.helsemelding.outbound.model.ExternalDeliveryState
import no.nav.helsemelding.outbound.model.ExternalStatus
import no.nav.helsemelding.ediadapter.model.v3.AppRecStatus as ExternalAppRecStatus

fun StatusInfo.translate(): ExternalStatus {
    val deliveryState = transportDeliveryState.translate()
    return apprecInfo?.translate(deliveryState, receiverHerId)
        ?: ExternalStatus(deliveryState, appRecStatus = null)
}

fun MetadataForMessageApprecInfoUpdated.translate(receiverHerId: Int): ExternalStatus? = nullable {
    ApprecInfo(
        appRecStatus = appRecStatus.bind(),
        appRecErrorList = appRecErrorList,
        appRecId = appRecMessageId.bind()
    )
        .translate(ExternalDeliveryState.ACKNOWLEDGED, receiverHerId)
}

fun DeliveryState.translate(): ExternalDeliveryState = when (this) {
    DeliveryState.UNCONFIRMED -> ExternalDeliveryState.UNCONFIRMED
    DeliveryState.ACKNOWLEDGED -> ExternalDeliveryState.ACKNOWLEDGED
    DeliveryState.REJECTED -> ExternalDeliveryState.REJECTED
    DeliveryState.ABANDONED -> ExternalDeliveryState.ABANDONED
}

fun AppRecError.toAppRecErrorMessage(): AppRecErrorMessage = AppRecErrorMessage(
    code = errorCode,
    description = description,
    oid = oid,
    details = details
)

private fun ApprecInfo.translate(deliveryState: ExternalDeliveryState, receiverHerId: Int): ExternalStatus =
    ExternalStatus(
        deliveryState = deliveryState,
        appRecStatus = appRecStatus?.translate(),
        apprec = AppRecPayload(
            id = appRecId,
            receiverHerId = receiverHerId,
            status = appRecStatus?.name,
            errorList = appRecErrorList.orEmpty().map { it.toAppRecErrorMessage() }
        )
    )

private fun ExternalAppRecStatus.translate(): AppRecStatus =
    when (this) {
        ExternalAppRecStatus.OK -> AppRecStatus.OK
        ExternalAppRecStatus.OK_ERROR_IN_MESSAGE_PART -> AppRecStatus.OK_ERROR_IN_MESSAGE_PART
        ExternalAppRecStatus.REJECTED -> AppRecStatus.REJECTED
    }
