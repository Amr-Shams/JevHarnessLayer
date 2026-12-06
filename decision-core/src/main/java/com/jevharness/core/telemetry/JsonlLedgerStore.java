package com.jevharness.core.telemetry;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jevharness.core.contract.DecisionLedgerEntry;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Append-only JSONL persistence for {@link DecisionLedgerEntry} records.
 */
public final class JsonlLedgerStore {

    private final Path ledgerFile;
    private final ObjectMapper mapper;

    public JsonlLedgerStore(Path ledgerFile) {
        this.ledgerFile = ledgerFile;
        this.mapper = new ObjectMapper()
                .findAndRegisterModules()
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    public synchronized void append(DecisionLedgerEntry entry) {
        try {
            if (ledgerFile.getParent() != null) {
                Files.createDirectories(ledgerFile.getParent());
            }
            String line = mapper.writeValueAsString(entry) + System.lineSeparator();
            Files.writeString(
                    ledgerFile,
                    line,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.APPEND
            );
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to append ledger entry", e);
        }
    }
}
