package br.com.lazarin.processor.infra;

import br.com.lazarin.processor.domain.Message;
import br.com.lazarin.processor.domain.MessageRecord;
import br.com.lazarin.processor.domain.MessageStatus;
import br.com.lazarin.processor.domain.StatusUnavailableException;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.UpdateOptions;
import com.mongodb.client.model.Updates;
import com.mongodb.client.result.UpdateResult;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.interceptor.Interceptor;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;
import org.bson.Document;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * The record of every Message the Processor has taken (spec S7): one MongoDB
 * document per Message ID. Instants are kept to the millisecond. The
 * collection's indexes are created when the application starts, which fails if
 * MongoDB cannot be reached.
 *
 * <p>Calls block, so they must not come from an event loop.
 */
@ApplicationScoped
public class MessageStore {

    private static final String COLLECTION = "messages";

    private final MongoCollection<Document> messages;

    MessageStore(MongoClient client, @ConfigProperty(name = "quarkus.mongodb.database") String database) {
        messages = client.getDatabase(database).getCollection(COLLECTION);
    }

    /**
     * Reads the record of a Message, or empty when no document has its ID.
     *
     * @throws StatusUnavailableException if MongoDB did not answer the read
     */
    public Optional<MessageRecord> find(UUID messageId) {
        Document document;
        try {
            document = messages.find(Filters.eq("_id", messageId.toString())).first();
        } catch (RuntimeException failure) {
            throw new StatusUnavailableException(messageId, failure);
        }
        return Optional.ofNullable(document).map(MessageStore::toRecord);
    }

    /**
     * Records a Message as {@link MessageStatus#RECEIVED}, with no Attempts yet.
     * A Message already recorded is left exactly as it is, so a redelivery is
     * recorded like any other.
     *
     * @throws RecordingFailedException if the Message cannot be stored or
     *         MongoDB did not confirm the write
     */
    void recordReceived(Message message) {
        try {
            messages.updateOne(
                    Filters.eq("_id", message.messageId().toString()),
                    new Document("$setOnInsert", onFirstReceipt(message)),
                    new UpdateOptions().upsert(true));
        } catch (RuntimeException failure) {
            // Anything escaping the consumer would stop consumption, and nothing it says may reach a log.
            throw new RecordingFailedException(failure);
        }
    }

    /**
     * Records a Delivery that succeeded: the Message becomes
     * {@link MessageStatus#DELIVERED}, with the Attempts of this Delivery added
     * to its count.
     *
     * @throws RecordingFailedException if MongoDB did not confirm the update, or
     *         no document of this Message exists
     */
    void markDelivered(UUID messageId, int attempts) {
        UpdateResult result;
        try {
            result = messages.updateOne(
                    Filters.eq("_id", messageId.toString()),
                    Updates.combine(
                            Updates.set("status", MessageStatus.DELIVERED.name()),
                            Updates.set("deliveredAt", Date.from(Instant.now())),
                            Updates.inc("attempts", attempts)));
        } catch (RuntimeException failure) {
            throw new RecordingFailedException(failure);
        }
        if (result.getMatchedCount() == 0) {
            throw new RecordingFailedException("no recorded document to mark DELIVERED");
        }
    }

    /**
     * Records a Delivery that was abandoned: the Message becomes
     * {@link MessageStatus#FAILED}, with the Attempts of this Delivery added to
     * its count. A Message already DELIVERED stays so: another copy of it
     * reached the Subscriber, and the Subscriber has it.
     *
     * @throws RecordingFailedException if MongoDB did not confirm the update
     */
    void markFailed(UUID messageId, int attempts) {
        try {
            messages.updateOne(
                    Filters.and(
                            Filters.eq("_id", messageId.toString()),
                            Filters.ne("status", MessageStatus.DELIVERED.name())),
                    Updates.combine(
                            Updates.set("status", MessageStatus.FAILED.name()),
                            Updates.inc("attempts", attempts)));
        } catch (RuntimeException failure) {
            throw new RecordingFailedException(failure);
        }
    }

    private static MessageRecord toRecord(Document document) {
        Date deliveredAt = document.getDate("deliveredAt");
        return new MessageRecord(
                UUID.fromString(document.getString("_id")),
                MessageStatus.valueOf(document.getString("status")),
                // $inc keeps the stored numeric type (int32 or int64), so read the count as any number.
                document.get("attempts", Number.class).intValue(),
                document.getDate("submittedAt").toInstant(),
                document.getDate("receivedAt").toInstant(),
                deliveredAt == null ? null : deliveredAt.toInstant());
    }

    private static Document onFirstReceipt(Message message) {
        Document fields = new Document("source", message.source())
                .append("destination", message.destination())
                .append("originalText", message.originalText())
                // Throws for an instant too far from now for a BSON date.
                .append("submittedAt", Date.from(message.submittedAt()))
                .append("status", MessageStatus.RECEIVED.name())
                .append("attempts", 0)
                .append("receivedAt", Date.from(Instant.now()));
        if (message.translatedText() != null) {
            fields.append("translatedText", message.translatedText());
        }
        return fields;
    }

    // Ahead of the observers that start consuming.
    void createIndexes(@Observes @Priority(Interceptor.Priority.PLATFORM_BEFORE) StartupEvent started) {
        messages.createIndex(Indexes.compoundIndex(Indexes.ascending("status"), Indexes.descending("receivedAt")));
    }
}
