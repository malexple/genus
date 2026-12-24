package ru.mcs.genus.archive;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import ru.mcs.genus.config.GenusProperties;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.stream.Stream;

/** Удаляет загруженные для импорта архивы, которые так и не были импортированы или отменены. */
@Configuration
@EnableScheduling
public class ArchiveScheduling {

    private static final Duration MAX_AGE = Duration.ofHours(24);

    private final GenusProperties props;

    public ArchiveScheduling(GenusProperties props) {
        this.props = props;
    }

    public static Path importDir(GenusProperties props) {
        return Path.of(props.files().root()).toAbsolutePath().normalize().resolve("imports");
    }

    @Scheduled(fixedDelay = 3_600_000L, initialDelay = 60_000L)
    public void cleanup() {
        Path dir = importDir(props);
        if (!Files.isDirectory(dir)) {
            return;
        }
        Instant limit = Instant.now().minus(MAX_AGE);
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(Files::isRegularFile).forEach(f -> {
                try {
                    if (Files.getLastModifiedTime(f).toInstant().isBefore(limit)) {
                        Files.deleteIfExists(f);
                    }
                } catch (IOException ignored) {
                    // файл удалит следующий запуск
                }
            });
        } catch (IOException ignored) {
            // каталог недоступен, повторим в следующий раз
        }
    }
}
