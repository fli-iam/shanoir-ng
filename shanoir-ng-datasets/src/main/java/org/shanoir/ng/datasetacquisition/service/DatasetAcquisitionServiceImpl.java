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

package org.shanoir.ng.datasetacquisition.service;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import org.apache.solr.client.solrj.SolrServerException;
import org.shanoir.ng.dataset.model.Dataset;
import org.shanoir.ng.dataset.repository.DatasetRepository;
import org.shanoir.ng.dataset.security.DatasetSecurityService;
import org.shanoir.ng.dataset.service.DatasetService;
import org.shanoir.ng.datasetacquisition.model.DatasetAcquisition;
import org.shanoir.ng.datasetacquisition.repository.DatasetAcquisitionRepository;
import org.shanoir.ng.dicom.web.SeriesInstanceUIDHandler;
import org.shanoir.ng.dicom.web.StudyInstanceUIDAndSubjectNameHandler;
import org.shanoir.ng.dicom.web.service.DICOMWebService;
import org.shanoir.ng.shared.event.ShanoirEvent;
import org.shanoir.ng.shared.event.ShanoirEventService;
import org.shanoir.ng.shared.event.ShanoirEventType;
import org.shanoir.ng.shared.exception.EntityNotFoundException;
import org.shanoir.ng.shared.exception.ErrorModel;
import org.shanoir.ng.shared.exception.RestServiceException;
import org.shanoir.ng.shared.exception.ShanoirException;
import org.shanoir.ng.shared.service.SecurityService;
import org.shanoir.ng.solr.service.SolrService;
import org.shanoir.ng.storage.StorageException;
import org.shanoir.ng.storage.StorageService;
import org.shanoir.ng.utils.KeycloakUtil;
import org.shanoir.ng.utils.Utils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.util.Pair;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DatasetAcquisitionServiceImpl implements DatasetAcquisitionService {

    @Autowired
    private DatasetAcquisitionRepository repository;

    @Autowired
    @Lazy
    private DatasetSecurityService datasetSecurityService;

    @Autowired
    private SecurityService securityService;

    @Autowired
    private ShanoirEventService shanoirEventService;

    @Autowired
    private SolrService solrService;

    @Autowired
    @Lazy
    private DatasetService datasetService;

    @Autowired
    private StudyInstanceUIDAndSubjectNameHandler studyInstanceUIDHandler;

    @Autowired
    private DICOMWebService dicomWebService;

    @Autowired
    private SeriesInstanceUIDHandler seriesInstanceUIDHandler;

    @Autowired
    private DatasetAcquisitionAsyncService datasetAcquisitionAsyncService;

    @Autowired
    private StorageService storageService;

    @Autowired
    private DatasetRepository datasetRepository;

    private static final Logger LOG = LoggerFactory.getLogger(DatasetAcquisitionServiceImpl.class);

    @Override
    public List<DatasetAcquisition> findByStudyCard(Long studyCardId) {
        if (KeycloakUtil.getTokenRoles().contains("ROLE_ADMIN")) {
            return repository.findByStudyCardId(studyCardId);
        } else {
            List<Pair<Long, Long>> studyCenters = new ArrayList<>();
            Set<Long> unrestrictedStudies = new HashSet<>();
            securityService.getStudyCentersAndUnrestrictedStudies(studyCenters, unrestrictedStudies);
            return repository.findByStudyCardIdAndStudyCenterOrStudyIdIn(studyCardId, studyCenters, unrestrictedStudies);
        }
    }

    @Override
    public List<DatasetAcquisition> findByDatasetId(Long[] datasetIds) {
        // findDistinctByDatasetsIdIn() leaves each acquisition's "datasets" and "copies"
        // collections lazy, which then could blow up with a LazyInitializationException
        List<Long> acquisitionIds = repository.findDistinctByDatasetsIdIn(datasetIds).stream()
                .map(DatasetAcquisition::getId)
                .toList();
                // So we Re-fetch the matched acquisitions with both datasets and copies eagerly loaded
        return acquisitionIds.isEmpty() ? List.of() : repository.findByIdsWithDatasetsAndCopies(acquisitionIds);
    }

    @Override
    public Optional<DatasetAcquisition> findByExaminationAndSeriesInstanceUIDWithDatasets(Long examinationId, String seriesInstanceUID) {
        return repository.findByExaminationAndSeriesInstanceUIDWithDatasets(examinationId, seriesInstanceUID);
    }

    private DatasetAcquisition updateValues(DatasetAcquisition from, DatasetAcquisition to) {
        to.setAcquisitionEquipmentId(from.getAcquisitionEquipmentId());
        to.setExamination(from.getExamination());
        to.setDatasets(from.getDatasets());
        to.setRank(from.getRank());
        to.setSoftwareRelease(from.getSoftwareRelease());
        to.setSortingIndex(from.getSortingIndex());
        to.setStudyCard(from.getStudyCard());
        to.setAcquisitionStartTime(from.getAcquisitionStartTime()); // immutable
        to.setQualityTag(from.getQualityTag());
        updateExtraDataFilePathList(from, to);
        return to;
    }

    private void updateExtraDataFilePathList(DatasetAcquisition from, DatasetAcquisition to) {
        // Update extra data paths => delete files not present in the new list anymore
        if (to.getExtraDataFilePathList() != null) {
            for (String filePath : to.getExtraDataFilePathList()) {
                if (from.getExtraDataFilePathList() == null || !from.getExtraDataFilePathList().contains(filePath)) {
                    try {
                        storageService.deleteAcquisitionExtraData(to.getId(), filePath);
                    } catch (StorageException e) {
                        LOG.warn("Could not delete extra-data file {} for dataset acquisition {}", filePath, to.getId(), e);
                    }
                }
            }
        }
        // Persist a de-duplicated list so the same file name is never stored twice, whatever the client sends
        if (from.getExtraDataFilePathList() != null) {
            to.setExtraDataFilePathList(from.getExtraDataFilePathList().stream().distinct().collect(Collectors.toList()));
        } else {
            to.setExtraDataFilePathList(null);
        }
    }

    @Override
    public DatasetAcquisition findById(Long id) {
        return repository.findById(id).orElse(null);

    }

    @Override
    public List<DatasetAcquisition> findById(List<Long> ids) {
        return Utils.toList(repository.findAllById(ids));
    }

    @Override
    public Page<DatasetAcquisition> findPage(final Pageable pageable) {
        if (KeycloakUtil.getTokenRoles().contains("ROLE_ADMIN")) {
            return repository.findAll(pageable);
        } else {
            List<Pair<Long, Long>> studyCenters = new ArrayList<>();
            Set<Long> unrestrictedStudies = new HashSet<Long>();
            securityService.getStudyCentersAndUnrestrictedStudies(studyCenters, unrestrictedStudies);
            return repository.findPageByStudyCenterOrStudyIdIn(studyCenters, unrestrictedStudies, pageable);
        }
    }

    @Override
    public Collection<DatasetAcquisition> createAll(Collection<DatasetAcquisition> acquisitions) {
        Iterable<DatasetAcquisition> result = this.repository.saveAll(acquisitions);
        result.forEach(a -> indexDatasets(a));
        return StreamSupport.stream(result.spliterator(), false).collect(Collectors.toList());
    }

    @Override
    public DatasetAcquisition create(DatasetAcquisition entity, boolean indexDatasetsToSolr) {
        DatasetAcquisition savedEntity = repository.save(entity);
        if (indexDatasetsToSolr) {
            indexDatasets(savedEntity);
        }
        return savedEntity;
    }

    private void indexDatasets(DatasetAcquisition datasetAcquisition) {
        DatasetAcquisition acq = findByIdWithDatasets(datasetAcquisition.getId());
        if (acq != null && acq.getDatasets() != null && !acq.getDatasets().isEmpty()) {
            List<Long> datasetIds = acq.getDatasets().stream()
                    .map(Dataset::getId)
                    .collect(Collectors.toList());
            solrService.indexDatasets(datasetIds);
            LOG.info("Indexed {} datasets for acquisition {}", datasetIds.size(), datasetAcquisition.getId());
        } else {
            LOG.warn("No datasets found for acquisition {}", datasetAcquisition.getId());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public DatasetAcquisition findByIdWithDatasets(Long id) {
        return repository.findByIdWithDatasets(id).orElseThrow();
    }

    @Override
    public DatasetAcquisition update(DatasetAcquisition entity) throws EntityNotFoundException {
        final DatasetAcquisition entityDb = repository.findById(entity.getId()).orElse(null);
        if (entityDb == null) {
            throw new EntityNotFoundException(entity.getClass(), entity.getId());
        }
        // The acquisition fields are edited by study administrators with the expert role, the extra-data
        // files by importers: whatever the user is not allowed to change is dropped, not refused.
        if (!datasetSecurityService.hasRightOnDatasetAcquisition(entity.getId(), "CAN_IMPORT")) {
            entity.setExtraDataFilePathList(entityDb.getExtraDataFilePathList());
        }
        if (KeycloakUtil.isAdmin() || (KeycloakUtil.getTokenRoles().contains("ROLE_EXPERT")
                && datasetSecurityService.hasRightOnDatasetAcquisition(entity.getId(), "CAN_ADMINISTRATE"))) {
            if (!KeycloakUtil.isAdmin() && (entity.getExamination() == null
                    || !entityDb.getExamination().getId().equals(entity.getExamination().getId()))) {
                throw new AccessDeniedException("Cannot move the dataset acquisition to another examination, please ask an administrator.");
            }
            updateValues(entity, entityDb);
        } else {
            updateExtraDataFilePathList(entity, entityDb);
        }
        DatasetAcquisition acq = repository.save(entityDb);

        shanoirEventService.publishEvent(new ShanoirEvent(ShanoirEventType.UPDATE_DATASET_ACQUISITION_EVENT, entity.getId().toString(), KeycloakUtil.getTokenUserId(), "", ShanoirEvent.SUCCESS, acq.getExamination().getStudyId()));

        return acq;
    }

    @Override
    @Transactional(rollbackFor = { ShanoirException.class, StorageException.class })
    public DatasetAcquisition update(DatasetAcquisition entity, List<MultipartFile> files) throws ShanoirException, StorageException {
        if (CollectionUtils.isEmpty(files)) {
            return update(entity);
        }
        Long acquisitionId = entity.getId();
        // Only importers may add extra-data files: refuse before storing anything, the files would be orphaned
        if (!KeycloakUtil.isAdmin() && !datasetSecurityService.hasRightOnDatasetAcquisition(acquisitionId, "CAN_IMPORT")) {
            throw new AccessDeniedException("Adding extra data files requires the import right on the study.");
        }
        // A new file must not overwrite an existing one: it would be lost when cleaning up on failure
        for (MultipartFile file : files) {
            if (storageService.existsAcquisitionExtraData(acquisitionId, file.getOriginalFilename())) {
                throw new ShanoirException("A file named " + file.getOriginalFilename() + " already exists on this dataset acquisition.",
                        HttpStatus.UNPROCESSABLE_ENTITY.value());
            }
        }
        // Store the files before the update, as the update deletes from the storage the files removed from the list
        List<String> storedFileNames = new ArrayList<>();
        try {
            for (MultipartFile file : files) {
                if (addExtraData(acquisitionId, file) == null) {
                    throw new StorageException("Could not store extra data file " + file.getOriginalFilename()
                            + ", dataset acquisition not updated.", null);
                }
                storedFileNames.add(file.getOriginalFilename());
            }
            return update(entity);
        } catch (ShanoirException | StorageException | RuntimeException e) {
            // DB changes are rolled back, but files stored by this call are not: remove them
            for (String fileName : storedFileNames) {
                try {
                    storageService.deleteAcquisitionExtraData(acquisitionId, fileName);
                } catch (StorageException deleteException) {
                    LOG.error("Could not clean extra data file {} of dataset acquisition {}", fileName, acquisitionId, deleteException);
                }
            }
            throw e;
        }
    }

    @Transactional
    public Iterable<DatasetAcquisition> update(List<DatasetAcquisition> entities) {
        List<Long> ids = new ArrayList<>();
        for (DatasetAcquisition acq : entities) {
            ids.add(acq.getId());
        }
        final Iterable<DatasetAcquisition> entitiesDb = repository.findAllById(ids);
        // the doc says the order is not guaranteed for findAllById
        Map<Long, DatasetAcquisition> entityMap = new HashMap<Long, DatasetAcquisition>();
        for (DatasetAcquisition entity : entities) {
            entityMap.put(entity.getId(), entity);
        }
        for (DatasetAcquisition db : entitiesDb) {
            DatasetAcquisition entity = entityMap.get(db.getId());
            if (entity != null) {
                updateValues(entity, db);
            } else {
                throw new IllegalStateException("method input entities should match entitieDb from the database");
            }
        }
        Iterable<DatasetAcquisition> updatedAcqs = repository.saveAll(entitiesDb);

        for (DatasetAcquisition db : updatedAcqs) {
            shanoirEventService.publishEvent(new ShanoirEvent(ShanoirEventType.UPDATE_DATASET_ACQUISITION_EVENT, db.getId().toString(), KeycloakUtil.getTokenUserId(), "", ShanoirEvent.SUCCESS, db.getExamination().getStudyId()));
        }
        return updatedAcqs;
    }

    /**
     * Deletes children datasets then delete current acquisition
     * @param entity
     * @param event
     * @throws ShanoirException
     * @throws SolrServerException
     * @throws IOException
     * @throws RestServiceException
     */
    public void delete(DatasetAcquisition entity, ShanoirEvent event) throws ShanoirException, SolrServerException, IOException, RestServiceException {
        // Do not delete entity if it is the source. If getSourceId() is not null, it means it's a copy
        List<DatasetAcquisition> childDsAc = repository.findBySourceId(entity.getId());
        if (!CollectionUtils.isEmpty(childDsAc)) {
            throw new RestServiceException(
                    new ErrorModel(
                            HttpStatus.UNPROCESSABLE_ENTITY.value(),
                            "This datasetAcquisition is linked to another datasetAcquisition that was copied."
                    ));
        } else {
            // Delete the extra-data files attached to this acquisition
            try {
                storageService.deleteDirectoryAcquisitionExtraData(entity.getId());
            } catch (StorageException e) {
                LOG.warn("Could not delete extra-data directory for dataset acquisition {}", entity.getId(), e);
            }
            List<Dataset> datasets = entity.getDatasets();
            if (datasets != null) {
                List<Long> datasetIds = new ArrayList<>();
                for (Dataset ds : datasets) {
                    if (event != null) {
                        float progressMax = Float.valueOf(event.getEventProperties().get("progressMax"));
                        event.setProgress(event.getProgress() + (1f / progressMax));
                        shanoirEventService.publishEvent(event);
                    }

                    datasetIds.add(ds.getId());
                    datasetService.deleteById(ds.getId(), event);
                }
                if (!datasetIds.isEmpty()) solrService.deleteFromIndex(datasetIds);
            }
            // the acquisition itself only goes once its datasets are gone, this method being
            // called asynchronously by the acquisition deletion, its caller can not do it
            repository.deleteById(entity.getId());
        }
    }

    /**
     * Call by acquisition-details > delete. Also reject current acquisition from pacs
     * @param id
     * @param event
     * @throws ShanoirException
     * @throws SolrServerException
     * @throws IOException
     * @throws RestServiceException
     */
    @Override
    @Transactional
    public void deleteById(Long id, ShanoirEvent event) throws ShanoirException, SolrServerException, IOException, RestServiceException {
        final DatasetAcquisition acquisition = repository.findByIdsWithDatasetsAndCopies(id).orElseThrow(() -> new EntityNotFoundException(DatasetAcquisition.class, id));

        // Do not delete entity if it is the source (or if it has copies). If getSourceId() is not null, it means it's a copy
        if (!CollectionUtils.isEmpty(acquisition.getCopies())) {
            throw new RestServiceException(
                    new ErrorModel(
                            HttpStatus.UNPROCESSABLE_ENTITY.value(),
                            "This acquisition is linked to another acquisition that was copied."
                    ));
        }
        Map<String, String> eventProperties = new HashMap<>();
        eventProperties.put("progressMax", String.valueOf(acquisition.getDatasets().size()));
        event.setEventProperties(eventProperties);
        event.setMessage("Delete DatasetAcquisition with id : " + id);
        shanoirEventService.publishEvent(event);

        String studyInstanceUID = studyInstanceUIDHandler.findStudyInstanceUID(acquisition.getExamination());
        String seriesInstanceUID = seriesInstanceUIDHandler.findSeriesInstanceUID(acquisition);

        if (acquisition.getSource() == null)
            dicomWebService.rejectAcquisitionFromPacs(studyInstanceUID, seriesInstanceUID);

        datasetAcquisitionAsyncService.deleteByIdAsync(acquisition, event);
    }

    /**
     * Called by examination delete. Does not call reject from pacs as examination delete already does it
     * @param id
     * @param event
     * @throws ShanoirException
     * @throws SolrServerException
     * @throws IOException
     * @throws RestServiceException
     */
    public void deleteByIdCascade(Long id, ShanoirEvent event) throws ShanoirException, SolrServerException, IOException, RestServiceException {
        final DatasetAcquisition entity = repository.findByIdWithDatasets(id).orElse(null);
        if (entity == null) {
            throw new EntityNotFoundException("Cannot find entity with id = " + id);
        }
        if (event != null) {
            event.setMessage("Delete examination - datasetAcquisition with id : " + id);
            shanoirEventService.publishEvent(event);
        }
        // the examination deletion event reports this deletion, no acquisition event is published
        // here: one per acquisition would only flood the jobs
        delete(entity, event);
    }

    @Override
    public boolean isEmptyAndRemovable(Long id) throws EntityNotFoundException {
        final DatasetAcquisition entity = repository.findById(id).orElse(null);
        if (entity == null) {
            throw new EntityNotFoundException("Cannot find entity with id = " + id);
        }
        return datasetRepository.countByDatasetAcquisitionId(id) == 0 && isRemovable(entity);
    }

    /**
     * An emptied acquisition may only be removed automatically when it does not carry any data
     * of its own: extra-data files are uploaded on the acquisition itself and would be lost,
     * and a copy keeps a reference to the acquisition it was copied from.
     *
     * @param entity the acquisition
     * @return true when nothing but datasets is attached to this acquisition
     */
    private boolean isRemovable(DatasetAcquisition entity) {
        if (!CollectionUtils.isEmpty(entity.getExtraDataFilePathList())) {
            return false;
        }
        return CollectionUtils.isEmpty(repository.findBySourceId(entity.getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DatasetAcquisition> findAcquisitionsLeftEmptyBy(List<Long> datasetIds) {
        if (CollectionUtils.isEmpty(datasetIds)) {
            return Collections.emptyList();
        }
        // number of datasets about to be deleted, per acquisition
        Map<Long, Integer> deletedCountByAcquisitionId = new HashMap<>();
        for (Dataset dataset : datasetRepository.findAllById(datasetIds)) {
            if (dataset.getDatasetAcquisition() != null) {
                deletedCountByAcquisitionId.merge(dataset.getDatasetAcquisition().getId(), 1, Integer::sum);
            }
        }
        List<DatasetAcquisition> leftEmpty = new ArrayList<>();
        for (Map.Entry<Long, Integer> deletedCount : deletedCountByAcquisitionId.entrySet()) {
            Long acquisitionId = deletedCount.getKey();
            // the acquisition is left empty when all the datasets it holds are being deleted
            if (datasetRepository.countByDatasetAcquisitionId(acquisitionId) == deletedCount.getValue()) {
                repository.findById(acquisitionId).filter(this::isRemovable).ifPresent(leftEmpty::add);
            }
        }
        return leftEmpty;
    }

    @Override
    public List<DatasetAcquisition> findEmptyAcquisitions(Long studyId) {
        List<DatasetAcquisition> empty = studyId != null ? repository.findEmptyByStudyId(studyId) : repository.findEmpty();
        return empty.stream().filter(this::isRemovable).toList();
    }

    /**
     * Deletes an acquisition that does not hold any dataset anymore. Contrary to
     * {@link #deleteById(Long, ShanoirEvent)} this does not reject the series from the pacs:
     * every dataset of the acquisition has already been deleted one by one, and each of those
     * deletions rejected its own files, so nothing is left in the pacs to reject here.
     */
    @Override
    @Transactional
    public void deleteEmptyAcquisition(Long id) throws EntityNotFoundException, RestServiceException {
        final DatasetAcquisition entity = repository.findById(id).orElse(null);
        if (entity == null) {
            throw new EntityNotFoundException("Cannot find entity with id = " + id);
        }
        if (datasetRepository.countByDatasetAcquisitionId(id) != 0) {
            throw new RestServiceException(
                    new ErrorModel(
                            HttpStatus.UNPROCESSABLE_ENTITY.value(),
                            "This datasetAcquisition still holds datasets, it can not be removed as an empty one."
                    ));
        }
        if (!isRemovable(entity)) {
            throw new RestServiceException(
                    new ErrorModel(
                            HttpStatus.UNPROCESSABLE_ENTITY.value(),
                            "This datasetAcquisition holds extra data or has been copied, it can not be removed automatically."
                    ));
        }
        Long studyId = entity.getExamination() != null ? entity.getExamination().getStudyId() : null;
        try {
            storageService.deleteDirectoryAcquisitionExtraData(id);
        } catch (StorageException e) {
            LOG.warn("Could not delete extra-data directory for dataset acquisition {}", id, e);
        }
        repository.deleteById(id);
        LOG.info("Empty dataset acquisition with id {} has been removed", id);
        shanoirEventService.publishEvent(new ShanoirEvent(
                ShanoirEventType.DELETE_DATASET_ACQUISITION_EVENT,
                id.toString(),
                KeycloakUtil.getTokenUserId(),
                "Dataset acquisition " + id + " deleted, it did not hold any dataset anymore.",
                ShanoirEvent.SUCCESS,
                1f,
                studyId));
    }

    @Override
    public boolean existsByStudyCardId(Long studyCardId) {
        return repository.existsByStudyCard_Id(studyCardId);
    }

    private String addExtraData(final Long acquisitionId, final MultipartFile file) {
        try {
            LOG.info("Saving file {} for dataset acquisition: {}", file.getOriginalFilename(), acquisitionId);
            return storageService.storeAcquisitionExtraData(
                    acquisitionId,
                    file.getOriginalFilename(),
                    file.getInputStream(),
                    file.getContentType(),
                    file.getSize());
        } catch (Exception e) {
            LOG.error("Error while uploading file {} for dataset acquisition: {}. File not uploaded. {}",
                    file.getOriginalFilename(), acquisitionId, e);
            return null;
        }
    }

}
