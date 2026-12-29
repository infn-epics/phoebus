package org.phoebus.saveandrestore.util;

import org.epics.vtype.Alarm;
import org.epics.vtype.Display;
import org.epics.vtype.Time;
import org.epics.vtype.VDouble;
import org.epics.vtype.VType;
import org.phoebus.pv.PV;
import org.phoebus.pv.PVFactory;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * PVs "test://normal/name" and "test://silent/name" of a simulated server which handles the requests of a client in
 * sequence. Like a network connection, closing a PV discards requests that are under way. The silent server
 * does not respond.
 */
public class TestPVFactory implements PVFactory {

    /** Time in ms for a request to reach the server */
    private static final long DELAY = 50;

    /** Values in the server, by PV name */
    static final Map<String, Object> server = new ConcurrentHashMap<>();

    @Override
    public String getType() {
        return "test";
    }

    @Override
    public PV createPV(String name, String base_name) {
        return new TestPV(name, base_name.startsWith("silent/"));
    }

    private static class TestPV extends PV {

        private final boolean silent;
        private volatile boolean closed = false;
        private CompletableFuture<Void> lastRequest = CompletableFuture.completedFuture(null);

        TestPV(String name, boolean silent) {
            super(name);
            this.silent = silent;
            notifyListenersOfValue(VDouble.of(0.0, Alarm.none(), Time.now(), Display.none()));
        }

        private synchronized void submit(Runnable request) {
            lastRequest = lastRequest.thenRunAsync(() -> {
                if (!closed && !silent) {
                    request.run();
                }
            }, CompletableFuture.delayedExecutor(DELAY, TimeUnit.MILLISECONDS));
        }

        @Override
        public void write(Object value) {
            submit(() -> server.put(getName(), value));
        }

        @Override
        public CompletableFuture<VType> asyncRead() {
            CompletableFuture<VType> response = new CompletableFuture<>();
            submit(() -> response.complete(read()));
            return response;
        }

        @Override
        protected void close() {
            closed = true;
        }
    }
}
