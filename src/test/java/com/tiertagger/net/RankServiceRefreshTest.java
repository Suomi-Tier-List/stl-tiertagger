package com.tiertagger.net;

import com.sun.net.httpserver.HttpServer;
import com.tiertagger.util.TierUtils;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs the service against a small local server that can be made to fail. */
class RankServiceRefreshTest {
    @TempDir
    Path tempDir;

    private HttpServer server;
    private RankService service;
    private volatile int status = 200;
    private volatile String tier = "HT3";
    private final AtomicInteger profileRequests = new AtomicInteger();

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            boolean manifest = exchange.getRequestURI().getPath().endsWith("manifest");
            if (!manifest) profileRequests.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            String body = manifest ? "{\"player_ranks_version\":1,\"leaderboard_version\":1}"
                    : "{\"version\":1,\"leaderboard_version\":1,\"profiles\":[{\"name\":\"Alice\",\"tiers\":"
                            + "{\"sword\":{\"active\":\"" + tier + "\",\"peak\":null,\"retired\":null}}}]}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("ETag", "\"1\"");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        service = new RankService("http://127.0.0.1:" + server.getAddress().getPort() + "/",
                () -> tempDir.resolve("profiles.json"), () -> { });
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void forcedRefreshDownloadsAgainEvenWhenTheCacheIsCurrent() throws Exception {
        service.setActivePlayerNames(List.of("Alice"));
        assertTrue(refresh());
        assertEquals("HT3", sword());
        int before = profileRequests.get();

        tier = "HT2";
        assertTrue(refresh());
        assertTrue(profileRequests.get() > before);
        assertEquals("HT2", sword());
    }

    @Test
    void failedRefreshKeepsTheOldTimeAndTiersAndIsReported() throws Exception {
        service.setActivePlayerNames(List.of("Alice"));
        assertTrue(refresh());
        long updated = service.getSyncStatus().lastSuccessfulUpdateMillis();
        assertTrue(updated > 0);

        status = 503;
        Thread.sleep(20);
        assertFalse(refresh());
        assertEquals(updated, service.getSyncStatus().lastSuccessfulUpdateMillis());
        assertFalse(service.getSyncStatus().failedEndpoints().isEmpty());
        assertEquals("HT3", sword());

        status = 200;
        assertTrue(refresh());
        assertTrue(service.getSyncStatus().failedEndpoints().isEmpty());
        assertTrue(service.getSyncStatus().lastSuccessfulUpdateMillis() > updated);
    }

    @Test
    void lookupTellsFailureFromUnknownAndInvalidNames() throws Exception {
        assertEquals(RankService.LookupOutcome.INVALID_NAME, lookUp("not a name!"));
        assertEquals(RankService.LookupOutcome.OK, lookUp("Nobody"));
        assertTrue(service.getAllKitTiersForName("Nobody").isEmpty());
        assertEquals(RankService.LookupOutcome.OK, lookUp("alice"));
        assertEquals("HT3", sword());

        status = 503;
        assertEquals(RankService.LookupOutcome.FAILED, lookUp("Bob"));
        status = 200;
        assertEquals(RankService.LookupOutcome.OK, lookUp("Bob"));
    }

    private boolean refresh() throws Exception {
        return service.refreshNow().get(10, TimeUnit.SECONDS);
    }

    private RankService.LookupOutcome lookUp(String name) throws Exception {
        return service.refreshPlayerNow(name).get(10, TimeUnit.SECONDS);
    }

    private String sword() {
        return service.getAllKitTiersForName("Alice").get(TierUtils.KIT_SWORD);
    }
}
