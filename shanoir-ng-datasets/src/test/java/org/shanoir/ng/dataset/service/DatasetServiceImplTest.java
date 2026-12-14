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

package org.shanoir.ng.dataset.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.shanoir.ng.dataset.modality.BidsDataset;
import org.shanoir.ng.dataset.modality.MrDataset;
import org.shanoir.ng.dataset.model.Dataset;
import org.shanoir.ng.dataset.model.DatasetMetadata;
import org.shanoir.ng.dataset.repository.DatasetRepository;
import org.shanoir.ng.datasetacquisition.model.mr.MrDatasetAcquisition;
import org.shanoir.ng.datasetfile.DatasetFileRepository;
import org.shanoir.ng.examination.model.Examination;
import org.shanoir.ng.processing.service.DatasetProcessingService;
import org.shanoir.ng.property.service.DatasetPropertyService;
import org.shanoir.ng.shared.event.ShanoirEvent;
import org.shanoir.ng.shared.event.ShanoirEventService;
import org.shanoir.ng.shared.event.ShanoirEventType;
import org.shanoir.ng.shared.exception.RestServiceException;
import org.shanoir.ng.utils.KeycloakUtil;
import org.shanoir.ng.vip.processingResource.repository.ProcessingResourceRepository;
import org.shanoir.ng.utils.ModelsUtil;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;

import tools.jackson.databind.ObjectMapper;

/**
 * Unit tests of the dataset deletion guards and of the dataset update.
 *
 * A dataset that has been copied into another study is the source of its copies, which are mapped
 * with CascadeType.ALL: deleting it would delete the copies along with it. Both the direct deletion
 * and the one cascaded by a parent acquisition must refuse it.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DatasetServiceImplTest {

    private static final Long DATASET_ID = 11L;

    private final ShanoirEvent parentEvent = new ShanoirEvent(
            ShanoirEventType.DELETE_EXAMINATION_EVENT, "5970", 1L, "Deleting examination...",
            ShanoirEvent.IN_PROGRESS, 0f, 42L);

    @Mock
    private DatasetRepository repository;

    @Mock
    private DatasetAsyncService datasetAsyncService;

    @Mock
    private DatasetProcessingService processingService;

    @Mock
    private DatasetPropertyService propertyService;

    @Mock
    private ProcessingResourceRepository processingResourceRepository;

    @Mock
    private DatasetFileRepository datasetFileRepository;

    @Mock
    private ShanoirEventService shanoirEventService;

    @Mock
    private RabbitTemplate rabbitTemplate;

    @Mock
    private ObjectMapper objectMapper;

    @InjectMocks
    private DatasetServiceImpl service;

    private Dataset datasetWithCopies() {
        Dataset dataset = new MrDataset();
        dataset.setId(DATASET_ID);
        dataset.setDatasetExpressions(new ArrayList<>());
        Dataset copy = new MrDataset();
        copy.setId(12L);
        copy.setSource(dataset);
        dataset.setCopies(List.of(copy));
        return dataset;
    }

    private Dataset datasetWithoutCopies() {
        Dataset dataset = new MrDataset();
        dataset.setId(DATASET_ID);
        dataset.setDatasetExpressions(new ArrayList<>());
        dataset.setCopies(new ArrayList<>());
        return dataset;
    }

    @Test
    void deleteByIdRefusesToDeleteADatasetThatHasCopies() {
        when(repository.findById(DATASET_ID)).thenReturn(Optional.of(datasetWithCopies()));

        RestServiceException exception = assertThrows(RestServiceException.class,
                () -> service.deleteById(DATASET_ID));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY.value(), exception.getErrorModel().getCode().intValue());
        verify(repository, never()).delete(any(Dataset.class));
    }

    /**
     * The cascaded deletion goes through the very same guard since deleteByIdCascade() was
     * mutualized into deleteById(id, cascade): a copied dataset must not be dropped because its
     * parent acquisition is being deleted.
     */
    @Test
    void deleteByIdCascadeRefusesToDeleteADatasetThatHasCopies() throws Exception {
        when(repository.findById(DATASET_ID)).thenReturn(Optional.of(datasetWithCopies()));

        RestServiceException exception = assertThrows(RestServiceException.class,
                () -> service.deleteById(DATASET_ID, parentEvent));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY.value(), exception.getErrorModel().getCode().intValue());
        verify(repository, never()).delete(any(Dataset.class));
        verify(datasetAsyncService, never())
                .deleteDatasetFilesFromDiskAndPacsAsync(any(), anyBoolean(), anyLong(), any());
    }

    @Test
    void deleteByIdCascadeDeletesADatasetThatHasNoCopy() throws Exception {
        Dataset dataset = datasetWithoutCopies();
        when(repository.findById(DATASET_ID)).thenReturn(Optional.of(dataset));

        service.deleteById(DATASET_ID, parentEvent);

        verify(repository).delete(dataset);
        verify(propertyService).deleteByDatasetId(DATASET_ID);
    }

    /**
     * The processings of a deleted dataset are cleaned up along with it, and deleting a processing
     * deletes its output datasets: the parent event must reach them, or every processed dataset of
     * a deleted subject publishes a deletion event of its own.
     */
    @Test
    void deleteByIdCascadePropagatesTheParentEventToTheProcessings() throws Exception {
        when(repository.findById(DATASET_ID)).thenReturn(Optional.of(datasetWithoutCopies()));

        service.deleteById(DATASET_ID, parentEvent);

        verify(processingService).removeDatasetFromAllProcessingInput(DATASET_ID, parentEvent);
    }

    @Test
    void deleteByIdReportsItsOwnDeletionOfTheProcessingOutputs() throws Exception {
        when(repository.findById(DATASET_ID)).thenReturn(Optional.of(datasetWithoutCopies()));

        service.deleteById(DATASET_ID);

        verify(processingService).removeDatasetFromAllProcessingInput(eq(DATASET_ID), isNull());
    }

    /**
     * The subject of a dataset is not editable: a subject id sent in the update body must not
     * replace the one stored in database.
     */
    @Test
    void updateKeepsTheSubjectOfTheDatabase() throws Exception {
        Examination examination = new Examination();
        examination.setStudy(ModelsUtil.createStudy(1L, "study"));
        MrDatasetAcquisition acquisition = new MrDatasetAcquisition();
        acquisition.setExamination(examination);
        Dataset datasetDb = datasetWithoutCopies();
        datasetDb.setSubjectId(1L);
        datasetDb.setDatasetAcquisition(acquisition);
        when(repository.findByIdWithDatasetProcessing(DATASET_ID)).thenReturn(Optional.of(datasetDb));
        when(repository.save(any(Dataset.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Dataset dataset = datasetWithoutCopies();
        dataset.setSubjectId(2L);
        DatasetMetadata originMetadata = new DatasetMetadata();
        originMetadata.setId(1L);
        DatasetMetadata updatedMetadata = new DatasetMetadata();
        updatedMetadata.setId(2L);
        dataset.setOriginMetadata(originMetadata);
        dataset.setUpdatedMetadata(updatedMetadata);

        try (MockedStatic<KeycloakUtil> keycloakUtil = Mockito.mockStatic(KeycloakUtil.class)) {
            keycloakUtil.when(KeycloakUtil::getTokenUserId).thenReturn(1L);

            Dataset updated = service.update(dataset);

            assertEquals(1L, updated.getSubjectId());
        }
    }

    @Test
    void populateBidsFileNamesKeepsTheStoredFileNameOfEachBidsDataset() {
        BidsDataset eegElectrodes = new BidsDataset();
        eegElectrodes.setId(51L);
        BidsDataset ieegElectrodes = new BidsDataset();
        ieegElectrodes.setId(43L);
        MrDataset mr = new MrDataset();
        mr.setId(DATASET_ID);
        when(repository.findDatasetIdsAndFilePaths(Mockito.anyList())).thenReturn(List.of(
                new Object[] {51L, "file:///datasets/study-1/sub-4/ses-7/eeg/sub-4_ses-7_electrodes.tsv"},
                new Object[] {43L, "s3://bucket/study-1/sub-4/ses-7/ieeg/sub-4_ses-7_electrodes.tsv"}));

        service.populateBidsFileNames(List.of(eegElectrodes, ieegElectrodes, mr));

        assertEquals("sub-4_ses-7_electrodes.tsv", eegElectrodes.getFileName());
        assertEquals("sub-4_ses-7_electrodes.tsv", ieegElectrodes.getFileName());
        verify(repository).findDatasetIdsAndFilePaths(Mockito.argThat(ids -> !ids.contains(DATASET_ID)));
    }

    @Test
    void populateBidsFileNamesKeepsTheFirstFileOfADatasetWithSeveralFiles() {
        BidsDataset dataset = new BidsDataset();
        dataset.setId(51L);
        when(repository.findDatasetIdsAndFilePaths(Mockito.anyList())).thenReturn(List.of(
                new Object[] {51L, "file:///datasets/study-1/sub-4/ses-7/anat/sub-4_ses-7_T1w.nii.gz"},
                new Object[] {51L, "file:///datasets/study-1/sub-4/ses-7/anat/sub-4_ses-7_T1w_nii.gz"}));

        service.populateBidsFileNames(List.of(dataset));

        assertEquals("sub-4_ses-7_T1w.nii.gz", dataset.getFileName());
    }

    @Test
    void populateBidsFileNamesDoesNotQueryWithoutBidsDatasets() {
        MrDataset mr = new MrDataset();
        mr.setId(DATASET_ID);

        service.populateBidsFileNames(List.of(mr));

        verify(repository, never()).findDatasetIdsAndFilePaths(Mockito.anyList());
    }
}
