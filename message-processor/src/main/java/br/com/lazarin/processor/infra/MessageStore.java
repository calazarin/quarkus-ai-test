package br.com.lazarin.processor.infra;

import br.com.lazarin.processor.domain.Message;
import br.com.lazarin.processor.domain.MessageStatus;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.UpdateOptions;
import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.interceptor.Interceptor;
import java.time.Instant;
import java.util.Date;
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
class MessageStore {

    private static final String COLLECTION = "messages";

    private final MongoCollection<Document> messages;

    MessageStore(MongoClient client, @ConfigProperty(name = "quarkus.mongodb.database") String database) {
        messages = client.getDatabase(database).getCollection(COLLECTION);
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
