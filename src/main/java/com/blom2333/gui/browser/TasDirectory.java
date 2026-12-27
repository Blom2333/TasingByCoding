package com.blom2333.gui.browser;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

final class TasDirectory {
    private static final String TRASH = ".trash";
    private final Path root;

    TasDirectory(Path gameDirectory) throws IOException {
        root = Files.createDirectories(gameDirectory.resolve("tbc")).toRealPath();
    }

    Path create(Path directory, String name, boolean folder) throws IOException {
        Path parent = checked(directory);
        if (name.trim().isEmpty() || !name.equals(name.trim()) || name.endsWith(".")
                || name.matches("(?s).*[\\\\/:*?\"<>|\\p{Cntrl}].*")
                || name.matches("(?i)(con|prn|aux|nul|com[1-9]|lpt[1-9])(\\..*)?")
                || name.equalsIgnoreCase(TRASH)) {
            throw new IllegalArgumentException("Invalid name");
        }
        if (!folder && !hasExtension(name)) {
            name += ".tas";
        }
        if (name.length() > 255 || (!folder && name.length() == 4)) {
            throw new IllegalArgumentException("Invalid name");
        }
        Path target = parent.resolve(name);
        if (!parent.equals(target.getParent())) {
            throw new IllegalArgumentException("Expected a single name");
        }
        return folder ? Files.createDirectory(target) : Files.createFile(target);
    }

    void delete(Path directory, Path target) throws IOException {
        Path parent = checked(directory);
        Path entry = checked(target);
        if (!parent.equals(entry.getParent()) || !entry.equals(target)
                || (!Files.isDirectory(entry, NOFOLLOW_LINKS) && !isTasFile(entry))) {
            throw new IOException("Invalid deletion target: " + target);
        }
        Path trash = checked(root).resolve(TRASH);
        if (Files.notExists(trash, NOFOLLOW_LINKS)) {
            Files.createDirectory(trash);
        }
        validateTrash(trash);
        // Keep each original name intact, including repeated deletions.
        Path batch = Files.createTempDirectory(trash, System.currentTimeMillis() + "-");
        Files.move(entry, batch.resolve(entry.getFileName()));
    }

    private void validateTrash(Path trash) throws IOException {
        if (!Files.isDirectory(trash, NOFOLLOW_LINKS) || !trash.equals(trash.toRealPath())) {
            throw new IOException("Invalid trash directory");
        }
    }

    void emptyTrash() throws IOException {
        Path trash = checked(root).resolve(TRASH);
        if (Files.notExists(trash, NOFOLLOW_LINKS)) {
            return;
        }
        validateTrash(trash);
        // Never follow links. Reject redirected directories such as Windows junctions.
        Files.walkFileTree(trash, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (attrs.isOther() || !dir.equals(dir.toRealPath())) {
                    throw new IOException("Unexpected directory in trash: " + dir);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) {
                    throw error;
                }
                if (!dir.equals(trash)) {
                    Files.delete(dir);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    Path root() {
        return root;
    }

    private Path checked(Path path) throws IOException {
        Path real = path.toRealPath();
        if (!real.startsWith(root) || !real.equals(path) || real.startsWith(root.resolve(TRASH))) {
            throw new IOException("Outside the TAS directory: " + path);
        }
        return real;
    }

    private static boolean hasExtension(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".tas");
    }

    static String displayName(String name) {
        return name.length() > 4 && hasExtension(name) ? name.substring(0, name.length() - 4) : name;
    }

    private boolean isTasFile(Path path) {
        return hasExtension(path.getFileName().toString())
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
                if (current.equals(root) && TRASH.equalsIgnoreCase(path.getFileName().toString())) {
                    continue;
                }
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
