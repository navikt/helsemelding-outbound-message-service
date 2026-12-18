# helsemelding-outbound-message-service

The service manages the lifecycle of outgoing healthcare messages. It sends messages through the EDI adapter (EDI 2.0) or, during migration, Emottak on Kafka (EDI 1.0), follows their delivery progress, and publishes status updates so other services can track the outcome.

It connects outgoing messages on Kafka with the external messaging system and maintains a local record of each message's state and history.

## Message flow

1. **Receive and send.** An outgoing dialog message arrives on Kafka. The service routes it through the EDI adapter or Emottak and registers it for tracking.
2. **Follow progress.** The service follows delivery through adapter notifications or status messages from Emottak.
3. **Report and record.** Status updates are published to Kafka, then the new state and its history are recorded. Consumers receive updates while delivery is pending as well as when it completes or is rejected.

The service owns outgoing status notifications (`MESSAGE_SENT_STATE_UPDATED`, `MESSAGE_APPREC_INFO_UPDATED` and `MESSAGE_DELIVERY_STATE_UPDATED`) and deletes them after handling. Status notifications for untracked or terminal messages are deleted without fetching status. Incoming notifications (`NEW_MESSAGE` and `REFUSED_MESSAGE`) are ignored without deletion, leaving them available to other services.

## Delivery model

Delivery has two distinct stages: transport and application processing. Transport confirmation means the message has been delivered, while an application receipt (AppRec) describes whether the receiving application accepted it. Keeping these stages separate makes it clear what the service is waiting for and where a rejection occurred.

| Status | Meaning |
| --- | --- |
| `NEW` | Registered and awaiting delivery status |
| `PENDING_TRANSPORT` | Waiting for transport confirmation |
| `PENDING_APPREC` | Transport confirmed; waiting for an application receipt |
| `COMPLETED` | The application receipt indicates acceptance |
| `REJECTED_TRANSPORT` | The receiver rejected transport, or NHN gave up after failed sending attempts |
| `REJECTED_APPREC` | The receiving application rejected the message |
| `INVALID` | An observed transition or combination of statuses violates the domain rules |

Completed and rejected messages are terminal. `INVALID` reports a state evaluation failure and is not treated as a terminal delivery outcome by notification processing.

When NHN gives up delivery, the external status `ABANDONED` is preserved in state and history. The published outcome remains `REJECTED_TRANSPORT`, with error code `TRANSPORT_ABANDONED` to distinguish it from a receiver rejection.

The service evaluates the latest available status, so it does not need to observe every intermediate stage. A message may already be completed when its first notification is processed.

## Design

**Notification-driven updates.** The first EDI 2.0 status lookup verifies that the message has exactly one receiver. Subsequent delivery notifications can update transport directly. After transport acknowledgement, the service uses AppRec metadata and treats the party that triggered the notification as the receipt sender. It fetches status for send-state notifications and when metadata is incomplete, ambiguous or inconsistent with the recorded state.

**Restart recovery.** The service consumes unread notifications and deletes outgoing status notifications after successful processing or an intentional skip. Notifications that have not been deleted remain available after reconnection or restart. Stream and processing failures stop the application. Notification deletion failures are logged while processing continues. Replayed notifications do not produce new status events when the recorded outcome is unchanged.

**Explicit state rules.** Transport status and application receipt status determine the delivery outcome. Transition rules validate their consistency and prevent invalid progressions. Unchanged outcomes do not produce new status events.

**State and history.** PostgreSQL holds the current external status and a history of changes. They are recorded together in a transaction, supporting both ongoing processing and investigation of a message's lifecycle.

**Status events.** Kafka separates message publication from delivery tracking. Published updates carry the delivery status and relevant receipt or error information, allowing downstream services to react independently. Publication happens before local state is saved so failed publications can be retried.

## EDI 1.0 during migration

Selected recipients use Emottak over Kafka (EDI 1.0); other messages use the EDI adapter (EDI 2.0).
Both paths provide message history and publish outcomes on the service's existing status topic.

| Emottak status | Meaning | Published outcome |
| --- | --- | --- |
| `ACKNOWLEDGED` | The receiving application accepted the message | `COMPLETED` |
| `REJECTED` | The receiving application rejected the message | `REJECTED_APPREC` |
| `REJECTED_TRANSPORT` | Delivery failed permanently | `REJECTED_TRANSPORT` |
