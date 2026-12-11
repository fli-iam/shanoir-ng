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

package org.shanoir.ng.processing.service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.apache.solr.client.solrj.SolrServerException;
import org.shanoir.ng.dataset.model.Dataset;
import org.shanoir.ng.dataset.service.DatasetService;
import org.shanoir.ng.dataset.security.DatasetSecurityService;
import org.shanoir.ng.processing.model.DatasetProcessing;
import org.shanoir.ng.processing.repository.DatasetProcessingRepository;
import org.shanoir.ng.shared.exception.EntityNotFoundException;
import org.shanoir.ng.shared.exception.ErrorModel;
import org.shanoir.ng.shared.exception.RestServiceException;
import org.shanoir.ng.shared.event.ShanoirEvent;
import org.shanoir.ng.shared.event.ShanoirEventService;
import org.shanoir.ng.shared.event.ShanoirEventType;
import org.shanoir.ng.shared.exception.ShanoirException;
import org.shanoir.ng.solr.service.SolrService;
import org.shanoir.ng.utils.KeycloakUtil;
import org.shanoir.ng.vip.executionMonitoring.model.ExecutionMonitoring;
import org.shanoir.ng.vip.executionMonitoring.model.ExecutionStatus;
import org.shanoir.ng.vip.processingResource.repository.ProcessingResourceRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.xml.crypto.Data;

/**
 * center service implementation.
 *
 * @author msimon
 *
 */
@Service
public class DatasetProcessingServiceImpl implements DatasetProcessingService {

    @Autowired
    private DatasetProcessingRepository repository;

    @Autowired
    private ProcessingResourceRepository processingResourceRepository;

    @Autowired
    private DatasetService datasetService;

    @Autowired
    private DatasetSecurityService datasetSecurityService;

    @Autowired
    private SolrService solrService;

    @Autowired
    private ShanoirEventService eventService;

    protected DatasetProcessing updateValues(final DatasetProcessing from, final DatasetProcessing to) {
        to.setDatasetProcessingType(from.getDatasetProcessingType());
        to.setComment(from.getComment());
        to.setInputDatasets(from.getInputDatasets());
        to.setOutputDatasets(from.getOutputDatasets());
        to.setProcessingDate(from.getProcessingDate());
        to.setStudyId(from.getStudyId());
        return to;
    }

    @Override
    public DatasetProcessing create(final DatasetProcessing entity) {
        DatasetProcessing savedEntity = repository.save(entity);
        return savedEntity;
    }

    @Override
    public DatasetProcessing update(final DatasetProcessing entity) throws EntityNotFoundException {
        final Optional<DatasetProcessing> entityDbOpt = repository.findById(entity.getId());
        final DatasetProcessing entityDb = entityDbOpt.orElseThrow(
                () -> new EntityNotFoundException(entity.getClass(), entity.getId()));
        updateValues(entity, entityDb);
        return repository.save(entityDb);
    }

    @Override
    @Transactional
    public void deleteById(final Long id) throws ShanoirException, RestServiceException, SolrServerException, IOException {
        // A processing deleted on its own reports itself, and its output datasets are then deleted
        // under its event rather than publishing one deletion event each.
        ShanoirEvent event = new ShanoirEvent(
                ShanoirEventType.DELETE_DATASET_PROCESSING_EVENT,
                String.valueOf(id),
                KeycloakUtil.getTokenUserId(),
                "Delete dataset processing with id : " + id,
                ShanoirEvent.IN_PROGRESS,
                0f,
                repository.findById(id).map(DatasetProcessing::getStudyId).orElse(null));
        eventService.publishEvent(event);

        try {
            deleteById(id, event);
        } catch (Exception e) {
            event.setMessage("Dataset processing " + id + " could not be deleted : " + e.getMessage());
            event.setStatus(ShanoirEvent.ERROR);
            eventService.publishEvent(event);
            throw e;
        }

        event.setMessage("Dataset processing " + id + " deleted.");
        event.setProgress(1f);
        event.setStatus(ShanoirEvent.SUCCESS);
        eventService.publishEvent(event);
    }

    @Override
    @Transactional
    public void deleteById(final Long id, final ShanoirEvent parentEvent) throws ShanoirException, RestServiceException, SolrServerException, IOException {
        final DatasetProcessing processing = repository.findByIdWithOutputs(id)
                .orElseThrow(() -> new EntityNotFoundException("Cannot find dataset processing [" + id + "]"));

        // Load datasetProcessing output datasets
        List<Dataset> datasets = processing.getOutputDatasets();
        List<Long> datasetIds = datasets.stream().map(Dataset::getId).collect(Collectors.toList());

        // Check for rights. The study of the processing is checked on its own, as the output
        // datasets it would otherwise be deduced from may all have been deleted already, and an
        // empty dataset list is granted every right.
        boolean hasRights = datasetSecurityService.hasRightOnStudy(processing.getStudyId(), "CAN_ADMINISTRATE")
                && datasetSecurityService.hasRightOnEveryDataset(datasetIds, "CAN_ADMINISTRATE");

        if (!hasRights)
            throw new RestServiceException(
                    new ErrorModel(
                            HttpStatus.UNAUTHORIZED.value(),
                            "You don't have the right to delete processings on studies you don't administrate."
                    ));

        // delete associated ressources
        processingResourceRepository.deleteByProcessingId(id);

        for (Dataset ds : datasets) {
            datasetService.deleteById(ds.getId(), parentEvent);
            solrService.deleteFromIndex(ds.getId());
        }

        this.deleteByParentId(id, parentEvent);
        repository.deleteById(id);
    }

    /**
     * Unlink given dataset to all dataset processing
     *
     * @param datasetId
     */
    @Override
    public void removeDatasetFromAllProcessingInput(Long datasetId, ShanoirEvent parentEvent) throws ShanoirException, RestServiceException, SolrServerException, IOException {
        List<DatasetProcessing> processings = repository.findByInputIdWithInputs(datasetId);
        List<DatasetProcessing> toUpdate = new ArrayList<>();
        List<DatasetProcessing> toDelete = new ArrayList<>();

        for (DatasetProcessing processing : processings) {
            processing.getInputDatasets().removeIf(ds -> ds.getId().equals(datasetId));
            if (processing.getInputDatasets().isEmpty()) {
                // If processing is no more linked to a dataset, delete it
                toDelete.add(processing);
            } else {
                toUpdate.add(processing);
            }
        }
        for (DatasetProcessing proc : toDelete) {
            this.deleteById(proc.getId(), parentEvent);
        }
        repository.saveAll(toUpdate);
    }

    @Override
    public void deleteByParentId(Long id, ShanoirEvent parentEvent) throws ShanoirException, RestServiceException, SolrServerException, IOException {
        List<DatasetProcessing> processings = repository.findAllByParentId(id);
        for (DatasetProcessing child : processings) {
            this.deleteById(child.getId(), parentEvent);
        }
    }

    @Override
    public void validateDatasetProcessing(DatasetProcessing processing) throws RestServiceException, EntityNotFoundException {
        if (processing.getStudyId() == null) {
            ErrorModel error = new ErrorModel(HttpStatus.UNPROCESSABLE_ENTITY.value(), "Processing must be linked to a study.", null);
            throw new RestServiceException(error);
        }
        if (!(processing instanceof ExecutionMonitoring)) {
            if (processing.getInputDatasets() == null || processing.getInputDatasets().isEmpty()) {
                ErrorModel error = new ErrorModel(HttpStatus.UNPROCESSABLE_ENTITY.value(), "There must be at least one input dataset.", null);
                throw new RestServiceException(error);
            }
            for (Dataset dataset : processing.getInputDatasets()) {
                if (!processing.getStudyId().equals(datasetService.getStudyId(dataset))) {
                    ErrorModel error = new ErrorModel(HttpStatus.UNPROCESSABLE_ENTITY.value(), "Input dataset [" + dataset.getId() + "] is not linked to the processing study.", null);
                    throw new RestServiceException(error);
                }
            }
        }
    }

    @Transactional
    public void setRunningProcessingInFailure() {
        List<DatasetProcessing> processingList = repository.findAllByStatus(ExecutionStatus.RUNNING);
        for (DatasetProcessing processing : processingList) {
            processing.setProcessingStatus(ExecutionStatus.EXECUTION_FAILED);
        }
        repository.saveAll(processingList);
    }
}
