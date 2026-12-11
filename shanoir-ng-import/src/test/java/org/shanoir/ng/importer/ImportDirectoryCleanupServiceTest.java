/**
 * Shanoir NG - Import, manage and share neuroimaging data
 * Copyright (C) 2009-2019 Inria - https://www.inria.fr/
 * Contact us on https://project.inria.fr/shanoir/
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see https://www.gnu.org/licenses/gpl-3.0.html
 */

package org.shanoir.ng.importer;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for the cleanup of the import directory.
 */
public class ImportDirectoryCleanupServiceTest {

    private static final Duration MAX_AGE = Duration.ofDays(7);

    @TempDir
    private Path importDir;

    @Test
    public void removesExpiredUploadsAndKeepsTheUserFolder() throws IOException {
        createFile("12/345/series/image.dcm");
        Path archive = createFile("12/678.upload");
        expire(importDir);

        cleanUp(MAX_AGE);

        assertFalse(Files.exists(importDir.resolve("12/345")));
        assertFalse(Files.exists(archive));
        assertTrue(Files.isDirectory(importDir.resolve("12")));
    }

    @Test
    public void keepsAnUploadWithOneRecentFile() throws IOException {
        Path oldFile = createFile("12/345/series/old.dcm");
        Path recentFile = createFile("12/345/series/recent.dcm");
        expire(importDir);
        Files.setLastModifiedTime(recentFile, FileTime.from(Instant.now()));

        cleanUp(MAX_AGE);

        assertTrue(Files.exists(oldFile));
        assertTrue(Files.exists(recentFile));
    }

    @Test
    public void ignoresWhatIsNotInAUserFolder() throws IOException {
        Path vipResult = createFile("vip_uploads/12/result.nii");
        Path received = createFile("shanoir-dcmrcv/image.dcm");
        Path numberedFile = createFile("12345");
        expire(importDir);

        cleanUp(MAX_AGE);

        assertTrue(Files.exists(vipResult));
        assertTrue(Files.exists(received));
        assertTrue(Files.exists(numberedFile));
    }

    @Test
    public void doesNothingWithAZeroMaxAge() throws IOException {
        Path file = createFile("12/345/image.dcm");
        expire(importDir);

        cleanUp(Duration.ZERO);

        assertTrue(Files.exists(file));
    }

    private void cleanUp(Duration maxAge) {
        new ImportDirectoryCleanupService(importDir.toString(), maxAge).removeExpiredUploads();
    }

    private Path createFile(String relativePath) throws IOException {
        Path file = importDir.resolve(relativePath);
        Files.createDirectories(file.getParent());
        return Files.createFile(file);
    }

    /** Makes everything in the given tree look a month old. */
    private void expire(Path root) throws IOException {
        FileTime monthAgo = FileTime.from(Instant.now().minus(Duration.ofDays(30)));
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.toList()) {
                Files.setLastModifiedTime(path, monthAgo);
            }
        }
    }

}
