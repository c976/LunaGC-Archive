package emu.grasscutter.database;

import dev.morphia.Datastore;
import dev.morphia.mapping.Mapper;
import dev.morphia.mapping.codec.reader.DocumentReader;
import dev.morphia.mapping.codec.writer.DocumentWriter;
import org.bson.Document;
import org.bson.codecs.DecoderContext;

/**
 * Document/entity conversions for tests.
 *
 * <p>Morphia 2.4 removed {@code Mapper.toDocument} and {@code Mapper.fromDocument}; the datastore
 * codec registry is the supported replacement.
 */
public final class MorphiaDocuments {
    private MorphiaDocuments() {}

    /** Encodes {@code entity} to the document Morphia would store. */
    public static Document toDocument(Datastore datastore, Object entity) {
        return DocumentWriter.encode(entity, datastore.getMapper(), datastore.getCodecRegistry());
    }

    /** Decodes a document into {@code type}, following a stored discriminator when present. */
    public static <T> T fromDocument(Datastore datastore, Class<T> type, Document document) {
        Mapper mapper = datastore.getMapper();
        Class<?> actualType = type;
        if (document.containsKey(mapper.getConfig().discriminatorKey())) {
            actualType = mapper.getClass(document);
        }
        return type.cast(
                datastore
                        .getCodecRegistry()
                        .get(actualType)
                        .decode(
                                new DocumentReader(document, mapper.getConversions()),
                                DecoderContext.builder().build()));
    }
}
