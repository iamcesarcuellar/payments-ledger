-- A lane of the outbox stops when Kafka refuses one of its events for good (ADR 137).
--
-- The relay marks published only the prefix of a lane that Kafka confirmed (ADR 74). An event refused for good (a record
-- Kafka will never take) was sent again in every round, and so was everything after it in its lane: the lane never moved
-- again, and the events after the refused one reached the topic again and again. Now the relay stops the lane, says which
-- event stopped it and why, and no relay claims it until someone who has fixed the cause clears the stop.
ALTER TABLE common.outbox_lanes
    ADD COLUMN stopped_at timestamptz,
    ADD COLUMN stopped_by_event uuid,
    ADD COLUMN stopped_reason text,
    ADD CONSTRAINT outbox_lanes_stopped CHECK (
        (stopped_at IS NULL) = (stopped_by_event IS NULL) AND (stopped_at IS NULL) = (stopped_reason IS NULL)),
    ADD CONSTRAINT outbox_lanes_stopped_reason_length CHECK (char_length(stopped_reason) BETWEEN 1 AND 500);
