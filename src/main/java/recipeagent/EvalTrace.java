package recipeagent;

import com.google.gson.JsonObject;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class EvalTrace implements AutoCloseable {
    private CheckedExporter exporter;
    private SdkTracerProvider provider;

    public EvalTrace(JsonObject settings) {
        String header = settings.get("OTEL_EXPORTER_OTLP_TRACES_HEADERS").getAsString();
        exporter = new CheckedExporter(OtlpHttpSpanExporter.builder()
                .setEndpoint(settings.get("OTEL_EXPORTER_OTLP_TRACES_ENDPOINT").getAsString())
                .addHeader("Authorization", header.substring("Authorization=".length()))
                .setTimeout(Duration.ofSeconds(3))
                .build());
        provider = SdkTracerProvider.builder().addSpanProcessor(SimpleSpanProcessor.create(exporter)).build();
    }

    public Span startSpan(String name) {
        return provider.get("recipeagent").spanBuilder(name).startSpan();
    }

    public boolean isDelivered() {
        provider.forceFlush().join(4, TimeUnit.SECONDS);
        return !exporter.exports.isEmpty()
                && CompletableResultCode.ofAll(exporter.exports).join(4, TimeUnit.SECONDS).isSuccess();
    }

    @Override
    public void close() {
        provider.close();
    }

    private static class CheckedExporter implements SpanExporter {
        private SpanExporter exporter;
        private List<CompletableResultCode> exports = new ArrayList<>();

        private CheckedExporter(SpanExporter exporter) {
            this.exporter = exporter;
        }

        @Override
        public CompletableResultCode export(Collection<SpanData> spans) {
            CompletableResultCode result = exporter.export(spans);
            exports.add(result);
            return result;
        }

        @Override
        public CompletableResultCode flush() {
            return exporter.flush();
        }

        @Override
        public CompletableResultCode shutdown() {
            return exporter.shutdown();
        }
    }
}
