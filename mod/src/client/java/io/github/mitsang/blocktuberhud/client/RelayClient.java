package io.github.mitsang.blocktuberhud.client;

import io.github.mitsang.blocktuberhud.TrackingMessage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** One daemon thread that keeps a WebSocket to the local BlockTuber relay, retrying every 5 seconds. The URL must already be validated as loopback. */
final class RelayClient {
	private static final Logger LOG = LoggerFactory.getLogger("blocktuberhud");
	private final URI uri;
	private final String origin;
	private final Consumer<TrackingMessage.Message> sink;
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
	private final Thread thread = new Thread(this::run, "blocktuberhud-relay");
	private volatile boolean stopped;
	private volatile WebSocket ws;

	RelayClient(URI configured, Consumer<TrackingMessage.Message> sink) {
		// the loopback literal skips name resolution; the relay accepts 127.0.0.1 as Host and Origin
		String host = configured.getHost().equalsIgnoreCase("localhost") ? "127.0.0.1" : configured.getHost();
		int port = configured.getPort() == -1 ? 80 : configured.getPort();
		this.uri = URI.create("ws://" + host + ":" + port + (configured.getRawPath().isEmpty() ? "/" : configured.getRawPath())
			+ (configured.getRawQuery() == null ? "" : "?" + configured.getRawQuery()));
		this.origin = "http://" + host + ":" + port;
		this.sink = sink;
		thread.setDaemon(true);
		thread.start();
	}

	void stop() {
		stopped = true;
		thread.interrupt();
		WebSocket w = ws;
		if (w != null) w.abort();
		http.shutdownNow();
	}

	private void run() {
		while (!stopped) {
			CompletableFuture<Void> closed = new CompletableFuture<>();
			try {
				ws = http.newWebSocketBuilder().header("Origin", origin).connectTimeout(Duration.ofSeconds(3)).buildAsync(uri, new Listener(closed)).get();
				LOG.info("BlockTuber tracking connected to {}", uri);
				closed.get();
				LOG.info("BlockTuber tracking disconnected");
			} catch (InterruptedException e) {
				return;
			} catch (Exception e) {
				LOG.debug("BlockTuber relay not reachable: {}", e.toString());
			}
			ws = null;
			try {
				Thread.sleep(5000);
			} catch (InterruptedException e) {
				return;
			}
		}
	}

	private final class Listener implements WebSocket.Listener {
		private final CompletableFuture<Void> closed;
		private final StringBuilder text = new StringBuilder();
		private int bytes;
		private boolean tooBig;

		Listener(CompletableFuture<Void> closed) { this.closed = closed; }

		@Override
		public CompletionStage<?> onText(WebSocket w, CharSequence data, boolean last) {
			if (!tooBig) {
				bytes += data.toString().getBytes(StandardCharsets.UTF_8).length;
				if (bytes > TrackingMessage.MAX_BYTES) {
					tooBig = true;
					text.setLength(0);
				} else {
					text.append(data);
				}
			}
			if (last) {
				if (!tooBig) {
					TrackingMessage.Message m = TrackingMessage.parse(text.toString());
					if (m != null) sink.accept(m);
				}
				text.setLength(0);
				bytes = 0;
				tooBig = false;
			}
			w.request(1);
			return null;
		}

		@Override
		public CompletionStage<?> onBinary(WebSocket w, java.nio.ByteBuffer data, boolean last) {
			w.request(1);
			return null;
		}

		@Override
		public CompletionStage<?> onClose(WebSocket w, int code, String reason) {
			closed.complete(null);
			return null;
		}

		@Override
		public void onError(WebSocket w, Throwable error) {
			closed.complete(null);
		}
	}
}
