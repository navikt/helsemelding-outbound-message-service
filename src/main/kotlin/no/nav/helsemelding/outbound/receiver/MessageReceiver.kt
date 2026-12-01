package no.nav.helsemelding.outbound.receiver

import io.github.nomisRev.kafka.receiver.KafkaReceiver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import no.nav.helsemelding.outbound.model.DialogMessage
import no.nav.helsemelding.outbound.model.ReceivedDialogMessage
import org.apache.kafka.common.header.Headers
import kotlin.uuid.Uuid

class MessageReceiver(
    private val dialogMessageOutTopic: String,
    private val kafkaReceiver: KafkaReceiver<String, ByteArray>
) {
    fun receiveMessages(): Flow<ReceivedDialogMessage> =
        kafkaReceiver
            .receive(dialogMessageOutTopic)
            .map { record ->
                val headers = record.headers()

                ReceivedDialogMessage(
                    message = DialogMessage(
                        id = Uuid.parse(record.key()),
                        payload = record.value(),
                        sourceSystem = headers.sourceSystem(),
                        ediVersion = headers.ediVersion(),
                        officeSystem = headers.officeSystem()
                    ),
                    acknowledge = { record.offset.acknowledge() }
                )
            }

    private fun Headers.sourceSystem(): String =
        lastHeader("sourceSystem")?.value()?.decodeToString() ?: "UNKNOWN"

    private fun Headers.ediVersion(): String? =
        lastHeader("ediVersion")?.value()?.decodeToString()

    private fun Headers.officeSystem(): String? =
        lastHeader("officeSystem")?.value()?.decodeToString()
}
