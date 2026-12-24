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

package org.shanoir.uploader.nominativeData;

import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

import org.shanoir.ng.importer.model.ImportJobBase;
import org.shanoir.uploader.ShUpConfig;
import org.shanoir.uploader.utils.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * This class manages NominativeDataImportJob.
 * @author lvallet
 *
 */
public class NominativeDataImportJobManager {

    private static final Logger LOG = LoggerFactory.getLogger(NominativeDataImportJobManager.class);

    /**
     * Lock for synchronizing access to the import job file.
     */
    private static final Map<String, ReentrantLock> FILE_LOCKS = new ConcurrentHashMap<>();

    private File nominativeDataJobFile;

    /**
     * Initialize MoninativeDataImportJobManager with current nominative data folder path.
     * @param importFolderPath
     */
    public NominativeDataImportJobManager(final String importFolderPath) {
        this.nominativeDataJobFile = new File(
            importFolderPath
            + File.separatorChar
            + ShUpConfig.IMPORT_JOB_JSON);
        LOG.debug("ImportJobManager initialized with file: " + this.nominativeDataJobFile.getAbsolutePath());
    }

    /**
     * Initialize ImportJobManager with ImportJob file.
     * @param importJobFile
     */
    public NominativeDataImportJobManager(final File importJobFile) {
        this.nominativeDataJobFile = importJobFile;
        LOG.debug("ImportJobManager initialized with file: " + this.nominativeDataJobFile.getAbsolutePath());
    }

    private ReentrantLock getLock() {
        return FILE_LOCKS.computeIfAbsent(nominativeDataJobFile.getAbsolutePath(), k -> new ReentrantLock());
    }

    public File getImportJobFile() {
        return nominativeDataJobFile;
    }

    public void setImportJobFile(File importJobFile) {
        this.nominativeDataJobFile = importJobFile;
    }

    public ImportJobBase readImportJob() {
        ReentrantLock lock = getLock();
        lock.lock();
        try {
            return Util.mapper.readValue(this.nominativeDataJobFile, ImportJobBase.class);
        } catch (Exception e) {
            LOG.error("Error during import-job.json reading: {}", e.getMessage(), e);
            return null;
        } finally {
            lock.unlock();
        }
    }

    public void writeImportJob(ImportJobBase importJob) {
        ReentrantLock lock = getLock();
        lock.lock();
        try {
            Util.mapper.writerWithDefaultPrettyPrinter().writeValue(this.nominativeDataJobFile, importJob);
        } catch (Exception e) {
            LOG.error("Error during import-job.json writing: {}", e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

}
