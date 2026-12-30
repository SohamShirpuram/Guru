package com.janaseva.document;

import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class ClamAvClientTest {
    private static final byte[] EICAR =
            "X5O!P%@AP[4\\PZX54(P^)7CC)7}$EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*"
                    .getBytes(StandardCharsets.US_ASCII);

    @Test
    void disabledScannerFailsClosedAsUnavailable() {
        var client = new ClamAvClient(false, "127.0.0.1", 3310);
        assertEquals(DocumentService.ScanStatus.UNAVAILABLE, client.scan("%PDF-1.4".getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void instreamDetectsEicarAsInfectedAndBenignAsClean() throws Exception {
        try (ServerSocket server = new ServerSocket(0);
             ExecutorService pool = Executors.newSingleThreadExecutor()) {
            pool.submit(() -> {
                for (int i = 0; i < 2; i++) {
                    try (Socket s = server.accept()) {
                        var in = new java.io.DataInputStream(s.getInputStream());
                        byte[] header = new byte[10];
                        in.readFully(header);
                        var all = new java.io.ByteArrayOutputStream();
                        while (true) {
                            int len = in.readInt();
                            if (len <= 0) break;
                            byte[] chunk = in.readNBytes(len);
                            all.write(chunk);
                        }
                        String payload = all.toString(StandardCharsets.US_ASCII);
                        OutputStream out = s.getOutputStream();
                        if (payload.contains("EICAR-STANDARD-ANTIVIRUS-TEST-FILE")) {
                            out.write("stream: Eicar-Test-Signature FOUND\n".getBytes(StandardCharsets.US_ASCII));
                        } else {
                            out.write("stream: OK\n".getBytes(StandardCharsets.US_ASCII));
                        }
                        out.flush();
                    } catch (Exception ignored) {
                    }
                }
            });

            var client = new ClamAvClient(true, "127.0.0.1", server.getLocalPort());
            assertEquals(DocumentService.ScanStatus.CLEAN, client.scan("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII)));
            assertEquals(DocumentService.ScanStatus.INFECTED, client.scan(EICAR));
        }
    }
}
