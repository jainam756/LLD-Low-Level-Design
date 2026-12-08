package patterns;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public final class BuilderExample {
    record HttpRequest(String path, Duration timeout, Map<String, String> headers) {
        HttpRequest {
            Objects.requireNonNull(path);
            Objects.requireNonNull(timeout);
            if (!path.startsWith("/") || timeout.isZero() || timeout.isNegative()) {
                throw new IllegalArgumentException("Supply an absolute path and positive timeout");
            }
            headers = Map.copyOf(headers);
        }
    }

    interface RequestBuilder<T> {
        RequestBuilder<T> timeout(Duration timeout);
        RequestBuilder<T> header(String name, String value);
        T build();
    }

    static final class HttpRequestBuilder implements RequestBuilder<HttpRequest> {
        private final String path;
        private Duration timeout = Duration.ofSeconds(5);
        private final Map<String, String> headers = new HashMap<>();

        HttpRequestBuilder(String path) {
            this.path = path;
        }

        public HttpRequestBuilder timeout(Duration timeout) {
            this.timeout = timeout;
            return this;
        }

        public HttpRequestBuilder header(String name, String value) {
            headers.put(name, value);
            return this;
        }

        public HttpRequest build() {
            return new HttpRequest(path, timeout, headers);
        }
    }

    static final class RequestPreviewBuilder implements RequestBuilder<String> {
        private final String path;
        private Duration timeout = Duration.ofSeconds(5);
        private int headerCount;

        RequestPreviewBuilder(String path) {
            this.path = path;
        }

        public RequestBuilder<String> timeout(Duration timeout) {
            this.timeout = timeout;
            return this;
        }

        public RequestBuilder<String> header(String name, String value) {
            headerCount++;
            return this;
        }

        public String build() {
            return path + " with timeout " + timeout + " and " + headerCount + " configured header(s)";
        }
    }

    static <T> T prepareJsonRequest(RequestBuilder<T> builder) {
        return builder.timeout(Duration.ofSeconds(2))
                .header("Accept", "application/json")
                .build();
    }

    public static void main(String[] args) {
        System.out.println(prepareJsonRequest(new HttpRequestBuilder("/shows")));
        System.out.println(prepareJsonRequest(new RequestPreviewBuilder("/shows")));
    }
}
