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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;

/**
 * Removes old uploads from the import directory.
 *
 * The datasets microservice removes the folder of a DICOM or EEG import once it
 * has processed it. Nothing else removes the uploads which never get that far
 * (never submitted, or failed in this microservice), nor those of BIDS imports.
 *
 * Uploads are stored in one folder per user, named after the user id. Only the
 * content of those folders is considered, as the import directory is shared
 * with other microservices.
 */
@Service
public class ImportDirectoryCleanupService {

    private static final Logger LOG = LoggerFactory.getLogger(ImportDirectoryCleanupService.class);

    private static final Pattern USER_FOLDER_NAME = Pattern.compile("\\d+");

    private final Path importDir;

    private final Duration maxAge;

    public ImportDirectoryCleanupService(@Value("${shanoir.import.directory}") String importDir,
            @Value("${shanoir.import.cleanup.max-age:7d}") Duration maxAge) {
        this.importDir = Path.of(importDir);
        this.maxAge = maxAge;
    }

    /**
     * Removes every upload in which nothing was modified for longer than the
     * maximum age. A maximum age of zero disables the cleanup.
     */
    @Scheduled(cron = "0 30 * * * *")
    public void removeExpiredUploads() {
        if (maxAge.isZero() || maxAge.isNegative()) {
            return;
        }
        FileTime limit = FileTime.from(Instant.now().minus(maxAge));
        try (DirectoryStream<Path> userFolders = Files.newDirectoryStream(importDir, this::isUserFolder)) {
            for (Path userFolder : userFolders) {
                removeExpiredUploads(userFolder, limit);
            }
        } catch (IOException e) {
            LOG.error("Could not clean the import directory {}", importDir, e);
        }
    }

    private boolean isUserFolder(Path path) {
        return Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)
                && USER_FOLDER_NAME.matcher(path.getFileName().toString()).matches();
    }

    private void removeExpiredUploads(Path userFolder, FileTime limit) {
        try (DirectoryStream<Path> uploads = Files.newDirectoryStream(userFolder)) {
            for (Path upload : uploads) {
                removeIfExpired(upload, limit);
            }
        } catch (IOException e) {
            LOG.warn("Could not list the uploads of {}", userFolder, e);
        }
    }

    private void removeIfExpired(Path upload, FileTime limit) {
        try {
            if (!isModifiedSince(upload, limit)) {
                FileSystemUtils.deleteRecursively(upload);
                LOG.info("Removed expired upload {}", upload);
            }
        } catch (IOException | UncheckedIOException e) {
            // e.g. removed in the meantime by the import it belongs to
            LOG.warn("Could not remove the upload {}", upload, e);
        }
    }

    private boolean isModifiedSince(Path upload, FileTime limit) throws IOException {
        try (Stream<Path> paths = Files.walk(upload)) {
            return paths.anyMatch(path -> lastModified(path).compareTo(limit) > 0);
        }
    }

    private static FileTime lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

}
