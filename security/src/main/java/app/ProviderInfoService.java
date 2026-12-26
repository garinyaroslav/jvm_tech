package app;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Provider;
import java.security.Security;
import java.util.LinkedHashMap;
import java.util.Map;

public class ProviderInfoService {
    private final Map<String, Provider> used = new LinkedHashMap<>();
    private boolean recording = true;

    public void printProviders(Path listing) throws IOException {
        System.out.println("Провайдеры JCA в порядке приоритета");

        try (var writer = Files.newBufferedWriter(listing)) {
            int rank = 0;
            for (Provider provider : Security.getProviders()) {
                String header = "%d. %s %s; %s; сервисов: %d".formatted(
                        ++rank, provider.getName(), provider.getVersionStr(),
                        provider.getInfo(), provider.getServices().size());
                System.out.println(header);
                writer.write(header);
                writer.newLine();
                for (String service : provider.getServices().stream()
                        .map(s -> s.getType() + " / " + s.getAlgorithm())
                        .sorted().toList()) {
                    writer.write("  " + service);
                    writer.newLine();
                }
            }
        }

        System.out.println("Полный список: " + listing);
    }

    void record(String operation, Provider provider) {
        if (recording) {
            used.put(operation, provider);
        }
    }

    public String label(String operation) {
        Provider provider = used.get(operation);
        if (provider == null) {
            throw new IllegalStateException("Нет сведений о провайдере операции " + operation);
        }
        return provider.getName() + " " + provider.getVersionStr();
    }

    public void stopRecording() {
        recording = false;
    }
}
