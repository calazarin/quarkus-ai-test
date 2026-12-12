# Message Delivery

A study system where a person submits a text message (optionally with its translation) addressed from one Brazilian mobile number to another, and the system records it and delivers it to a Subscriber.

## Language

### The message

**Message**:
A text addressed from a Source to a Destination, carrying an Original text and optionally a Translated text, identified by a Message ID from Submission onward.
_Avoid_: SMS, event, payload, request

**Message ID**:
The unique identity a Message receives at Submission and keeps for its whole life, including every redelivery and every log line.
_Avoid_: correlation id, request id, event id

**Source**:
The Brazilian mobile number the Message is sent from.
_Avoid_: sender, origin, from

**Destination**:
The Brazilian mobile number the Message is addressed to.
_Avoid_: recipient, target, to

**Original text**:
The text the person wrote, exactly as intended to be read. Always present.
_Avoid_: body, content, source text

**Translated text**:
An optional rendering of the Original text in another language, supplied by the person who submits the Message. The system never produces or alters it.
_Avoid_: translation result, target text

### The lifecycle

**Draft**:
What a person has typed into the form, not yet accepted by the system and so not yet a Message.
_Avoid_: payload, form data

**Submission**:
The act of a person handing a valid Message to the system; it ends when the system has durably accepted the Message.
_Avoid_: post, publish, send

**Delivery**:
The act of handing a recorded Message to the Subscriber and having the Subscriber accept it.
_Avoid_: dispatch, forward, notify

**Attempt**:
One try at Delivery. A Message may need several Attempts before Delivery succeeds or is abandoned.
_Avoid_: retry (a retry is any Attempt after the first)

**Retry copy**:
The copy of a Message the Processor puts on a retry queue after a failed Attempt. It is delivered again when its wait is over and carries the Attempts made so far.
_Avoid_: delayed message, retry message

**Subscriber**:
The party that receives Messages on Delivery and keeps a record of each one it received.
_Avoid_: consumer, listener, receiver

**Message status**:
Where a Message stands in its lifecycle: **Received** (recorded, not yet delivered), **Delivered** (the Subscriber accepted it), or **Failed** (Delivery abandoned).
_Avoid_: state, stage

**Dead-lettered message**:
A Message the system gave up on, because its Delivery was abandoned or it could not be recorded, and which is set aside, untouched, for a person to inspect.
_Avoid_: poison message, error message, failed queue item

**Redrive**:
Moving a Dead-lettered message back to the Processor's queue, so that it gets another Delivery. Done by the operator with `scripts/redrive-dlq.sh` (S17).
_Avoid_: replay, requeue, retry (a retry is an Attempt within one Delivery)
