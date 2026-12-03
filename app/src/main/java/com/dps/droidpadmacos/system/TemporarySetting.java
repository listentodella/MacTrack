package com.dps.droidpadmacos.system;

/** A journaled, reversible override of an existing boolean vendor setting. */
public final class TemporarySetting implements AutoCloseable {
    public interface Store {
        String read() throws Exception;
        void write(String value) throws Exception;
        String saved() throws Exception;
        void save(String value) throws Exception;
        void clear() throws Exception;
    }

    private final Store store;
    private boolean acquired;

    public TemporarySetting(Store store) { this.store = store; }

    public boolean acquire() throws Exception {
        if (acquired) return true;
        close(); // Recover an interrupted previous session before taking a new snapshot.
        if (!"1".equals(store.read())) return false; // Never invent settings on other firmware.
        store.save("1"); // Durable recovery must precede the system write.
        try {
            store.write("0");
            if (!"0".equals(store.read())) throw new IllegalStateException("Override was not applied");
            acquired = true;
            return true;
        } catch (Exception failure) {
            try { close(); } catch (Exception restore) { failure.addSuppressed(restore); }
            throw failure;
        }
    }

    public boolean acquired() { return acquired; }

    @Override public void close() throws Exception {
        acquired = false;
        String original = store.saved();
        if (original == null) return;
        if (!"1".equals(original)) throw new IllegalStateException("Invalid recovery value");
        if ("0".equals(store.read())) {
            store.write(original);
            if (!original.equals(store.read())) throw new IllegalStateException("Restore was not applied");
        }
        // Preserve an external change; only undo the zero written by this override.
        store.clear();
    }
}
