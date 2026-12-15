package com.blom2333.client.ui;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

final class TasDirectory {
    private final Path root;

    TasDirectory(Path gameDirectory) throws IOException {
        root = Files.createDirectories(gameDirectory.resolve("tbc")).toRealPath();
    }

    Path root() {
        return root;
    }

    private Path checked(Path path) throws IOException {
        Path real = path.toRealPath();
        if (!real.startsWith(root)) {
            throw new IOException("Outside the TAS directory: " + path);
        }
        return real;
    }

    private boolean isTasFile(Path path) {
        return path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".tas")
                && Files.isRegularFile(path, NOFOLLOW_LINKS);
    }

    Path openFile(Path path) throws IOException {
        Path real = checked(path);
        if (!isTasFile(path) || !isTasFile(real)) {
            throw new IOException("Not a TAS file: " + path);
        }
        return real;
    }

    List<Path> list(Path directory) throws IOException {
        Path current = checked(directory);
        List<Path> folders = new ArrayList<>();
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(current)) {
            for (Path path : stream) {
                if (Files.isDirectory(path, NOFOLLOW_LINKS)) {
                    folders.add(path);
                } else if (isTasFile(path)) {
                    files.add(path);
                }
            }
        }
        Comparator<Path> byName = Comparator.comparing(p -> p.getFileName().toString(), String.CASE_INSENSITIVE_ORDER);
        folders.sort(byName);
        files.sort(byName);
        if (!current.equals(root)) {
            folders.add(0, current.getParent());
        }
        folders.addAll(files);
        return folders;
    }
}
