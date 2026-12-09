package com.g4.msmdpclinique;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.MongoDBContainer;

/**
 * One MongoDB container for the whole test run, shared by every integration test class: it is started once, when
 * this class is first loaded, and stopped when the JVM exits. Starting one per class cost 10-15 s each, and a
 * container field of its own in each class also kept Spring from reusing a context between classes with the same
 * configuration. Every class empties the collections it uses in {@code @BeforeEach}, so none sees another's data.
 */
public abstract class AbstractMongoIntegrationTest {

    @ServiceConnection
    static final MongoDBContainer MONGO = new MongoDBContainer("mongo:7");

    static {
        MONGO.start();
    }
}
