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

package org.shanoir.ng.importer.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.dcm4che3.data.Attributes;
import org.dcm4che3.data.Sequence;
import org.dcm4che3.data.Tag;
import org.dcm4che3.data.VR;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.shanoir.ng.dataset.model.Dataset;
import org.shanoir.ng.dataset.model.DatasetExpression;
import org.shanoir.ng.dataset.model.DatasetExpressionFormat;
import org.shanoir.ng.dataset.modality.MrDataset;
import org.shanoir.ng.dataset.modality.RtDataset;
import org.shanoir.ng.dataset.security.DatasetSecurityService;
import org.shanoir.ng.dataset.service.DatasetService;
import org.shanoir.ng.datasetacquisition.model.mr.MrDatasetAcquisition;
import org.shanoir.ng.datasetfile.DatasetFile;
import org.shanoir.ng.dicom.web.STOWRSMultipartRequestFilter;
import org.shanoir.ng.dicom.web.SeriesInstanceUIDHandler;
import org.shanoir.ng.dicom.web.StudyInstanceUIDAndSubjectNameHandler;
import org.shanoir.ng.examination.model.Examination;
import org.shanoir.ng.examination.repository.ExaminationRepository;
import org.shanoir.ng.shared.exception.RestServiceException;
import org.shanoir.ng.shared.exception.ShanoirException;
import org.shanoir.ng.shared.model.Study;
import org.shanoir.ng.shared.model.Subject;
import org.shanoir.ng.shared.repository.SubjectRepository;
import org.shanoir.ng.shared.security.rights.StudyUserRight;
import org.shanoir.ng.solr.service.SolrService;
import org.shanoir.ng.utils.KeycloakUtil;
import org.springframework.http.HttpStatus;

/**
 * Tests for the CAN_ANNOTATE rights check on study level in DicomSEGAndSRImporterService.
 *
 * @author Adam Fragkiadakis
 */
@ExtendWith(MockitoExtension.class)
public class DicomSEGAndSRImporterServiceTest {

    private static final Long STUDY_ID = 1L;

    private static final String USER_NAME = "testUser";

    private static final Long USER_ID = 42L;

    private static final String STUDY_INSTANCE_UID = "1.2.840.113619.2.1.1";

    private static final String SERIES_INSTANCE_UID = "1.2.840.113619.2.1.2";

    private static final String SOP_INSTANCE_UID = "1.2.840.113619.2.1.3";

    private static final Long SUBJECT_ID = 10L;

    @Mock
    private ExaminationRepository examinationRepository;

    @Mock
    private SolrService solrService;

    @Mock
    private DatasetService datasetService;

    @Mock
    private DatasetSecurityService datasetSecurityService;

    @Mock
    private SubjectRepository subjectRepository;

    @Mock
    private StudyInstanceUIDAndSubjectNameHandler studyInstanceUIDHandler;

    @Mock
    private SeriesInstanceUIDHandler seriesInstanceUIDHandler;

    @Mock
    private DicomImporterService dicomImporterService;

    @InjectMocks
    private DicomSEGAndSRImporterService dicomSEGAndSRImporterService;

    private Attributes metaInformationAttributes;

    private Attributes datasetAttributes;

    private Examination examination;

    @BeforeEach
    public void setup() {
        metaInformationAttributes = new Attributes();
        datasetAttributes = new Attributes();
        datasetAttributes.setString(Tag.StudyInstanceUID, VR.UI, STUDY_INSTANCE_UID);
        Study study = new Study();
        study.setId(STUDY_ID);
        examination = new Examination();
        examination.setStudy(study);
        // nonOhifRequest == true: examination is resolved directly from the repository
        // (lenient: the tests of requests coming from the viewer resolve it by its virtual UID)
        Mockito.lenient().when(examinationRepository.findByStudyInstanceUID(STUDY_INSTANCE_UID))
                .thenReturn(Optional.of(examination));
    }

    @Test
    public void importDicomSEGAndSRRefusedWithoutCanAnnotateOrCanImportRight() {
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name())).thenReturn(false);
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_IMPORT.name())).thenReturn(false);
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ADMINISTRATE.name())).thenReturn(false);
        try (MockedStatic<KeycloakUtil> keycloakUtilMock = Mockito.mockStatic(KeycloakUtil.class)) {
            keycloakUtilMock.when(KeycloakUtil::getTokenUserName).thenReturn(USER_NAME);
            RestServiceException exception = assertThrows(RestServiceException.class,
                    () -> dicomSEGAndSRImporterService.importDicomSEGAndSR(metaInformationAttributes, datasetAttributes, "SEG", true));
            assertEquals(HttpStatus.FORBIDDEN.value(), exception.getErrorModel().getCode());
        }
        // The import must be refused before any dataset is persisted
        verifyNoInteractions(datasetService);
    }

    @Test
    public void importDicomSEGAndSRProceedsWithCanAnnotateRight() throws Exception {
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name())).thenReturn(true);
        // No ReferencedSeriesSequence in the SEG: the import continues past the rights
        // check and only stops later, when the source dataset cannot be found (returns false)
        boolean result = dicomSEGAndSRImporterService.importDicomSEGAndSR(metaInformationAttributes, datasetAttributes, "SEG", true);
        assertFalse(result);
        verify(datasetSecurityService).hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name());
        // The source dataset was not found, so nothing is persisted
        verifyNoInteractions(datasetService);
    }

    @Test
    public void importDicomSEGAndSRProceedsWithCanImportRightOnly() throws Exception {
        // A user with CAN_IMPORT but not CAN_ANNOTATE is also allowed to import annotations
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name())).thenReturn(false);
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_IMPORT.name())).thenReturn(true);
        // No ReferencedSeriesSequence in the SEG: the import continues past the rights
        // check and only stops later, when the source dataset cannot be found (returns false)
        boolean result = dicomSEGAndSRImporterService.importDicomSEGAndSR(metaInformationAttributes, datasetAttributes, "SEG", true);
        assertFalse(result);
        verify(datasetSecurityService).hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_IMPORT.name());
        // The source dataset was not found, so nothing is persisted
        verifyNoInteractions(datasetService);
    }

    @Test
    public void importDicomSEGAndSRProceedsWithCanAdministrateRightOnly() throws Exception {
        // a study administrator (study-scoped admin) is also allowed to import annotations
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name())).thenReturn(false);
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_IMPORT.name())).thenReturn(false);
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ADMINISTRATE.name())).thenReturn(true);
        // No ReferencedSeriesSequence in the SEG: the import continues past the rights
        // check and only stops later, when the source dataset cannot be found (returns false)
        boolean result = dicomSEGAndSRImporterService.importDicomSEGAndSR(metaInformationAttributes, datasetAttributes, "SEG", true);
        assertFalse(result);
        verify(datasetSecurityService).hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ADMINISTRATE.name());
        // The source dataset was not found, so nothing is persisted
        verifyNoInteractions(datasetService);
    }

    @Test
    public void importDicomSEGAndSRAssignsUserIdWithCanAnnotateRight() throws Exception {
        wireSourceDatasetAndSegReferences();
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name())).thenReturn(true);
        when(datasetService.create(any())).thenAnswer(invocation -> invocation.getArgument(0));
        ArgumentCaptor<Dataset> datasetCaptor = ArgumentCaptor.forClass(Dataset.class);
        try (MockedStatic<KeycloakUtil> keycloakUtilMock = Mockito.mockStatic(KeycloakUtil.class)) {
            keycloakUtilMock.when(KeycloakUtil::getTokenUserName).thenReturn(USER_NAME);
            keycloakUtilMock.when(KeycloakUtil::getTokenUserId).thenReturn(USER_ID);
            boolean result = dicomSEGAndSRImporterService.importDicomSEGAndSR(metaInformationAttributes, datasetAttributes, "SEG", true);
            assertTrue(result);
        }
        verify(datasetService).create(datasetCaptor.capture());
        // The annotator is recorded as the owner of the created annotation dataset
        assertEquals(USER_ID, datasetCaptor.getValue().getUserId());
    }

    @Test
    public void importDicomSEGAndSRDoesNotAssignUserIdWithCanImportRightOnly() throws Exception {
        wireSourceDatasetAndSegReferences();
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name())).thenReturn(false);
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_IMPORT.name())).thenReturn(true);
        when(datasetService.create(any())).thenAnswer(invocation -> invocation.getArgument(0));
        ArgumentCaptor<Dataset> datasetCaptor = ArgumentCaptor.forClass(Dataset.class);
        boolean result = dicomSEGAndSRImporterService.importDicomSEGAndSR(metaInformationAttributes, datasetAttributes, "SEG", true);
        assertTrue(result);
        verify(datasetService).create(datasetCaptor.capture());
        // A CAN_IMPORT-only import does not record an annotator
        assertNull(datasetCaptor.getValue().getUserId());
    }

    @Test
    public void importDicomSEGAndSRDoesNotAssignUserIdWithCanAdministrateRightOnly() throws Exception {
        wireSourceDatasetAndSegReferences();
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name())).thenReturn(false);
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_IMPORT.name())).thenReturn(false);
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ADMINISTRATE.name())).thenReturn(true);
        when(datasetService.create(any())).thenAnswer(invocation -> invocation.getArgument(0));
        ArgumentCaptor<Dataset> datasetCaptor = ArgumentCaptor.forClass(Dataset.class);
        boolean result = dicomSEGAndSRImporterService.importDicomSEGAndSR(metaInformationAttributes, datasetAttributes, "SEG", true);
        assertTrue(result);
        verify(datasetService).create(datasetCaptor.capture());
        // A study-administrator import behaves like CAN_IMPORT: no annotator is recorded
        assertNull(datasetCaptor.getValue().getUserId());
    }

    @Test
    public void importDicomSEGAndSRRecordsNothingWhenThePacsFails() throws Exception {
        wireSourceDatasetAndSegReferences();
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name())).thenReturn(false);
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_IMPORT.name())).thenReturn(true);
        lenient().when(datasetService.create(any())).thenAnswer(invocation -> invocation.getArgument(0));
        doThrow(new ShanoirException("PACS failure"))
                .when(dicomImporterService).sendToPacs(metaInformationAttributes, datasetAttributes);

        assertFalse(dicomSEGAndSRImporterService.importDicomSEGAndSR(metaInformationAttributes, datasetAttributes, "SEG", true));

        verifyNoInteractions(datasetService, solrService);
    }

    /**
     * Wires the examination with a source dataset and adds the matching SEG
     * references to the DICOM attributes, so the import reaches dataset creation.
     */
    @Test
    public void importDicomRTStructProceedsWithCanAnnotateRight() throws Exception {
        wireSourceDatasetAndRtStructReferences();
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name())).thenReturn(true);
        when(datasetService.create(any())).thenAnswer(invocation -> invocation.getArgument(0));
        ArgumentCaptor<Dataset> datasetCaptor = ArgumentCaptor.forClass(Dataset.class);
        try (MockedStatic<KeycloakUtil> keycloakUtilMock = Mockito.mockStatic(KeycloakUtil.class)) {
            keycloakUtilMock.when(KeycloakUtil::getTokenUserId).thenReturn(USER_ID);
            boolean result = dicomSEGAndSRImporterService.importDicomSEGAndSR(metaInformationAttributes, datasetAttributes,
                    STOWRSMultipartRequestFilter.DICOM_MODALITY_RTSTRUCT, true);
            assertTrue(result);
        }
        verify(datasetService).create(datasetCaptor.capture());
        assertTrue(datasetCaptor.getValue() instanceof RtDataset);
    }

    /**
     * What the viewer sends: its virtual examination UID as study, its virtual series UID as source series and
     * the virtual examination UID as referenced study. All three must be the real PACS UIDs when stored.
     */
    @Test
    public void importDicomRTStructFromTheViewerStoresRealUids() throws Exception {
        String virtualStudy = StudyInstanceUIDAndSubjectNameHandler.PREFIX + "811";
        String virtualSeries = StudyInstanceUIDAndSubjectNameHandler.PREFIX + "1091";
        wireSourceDatasetAndRtStructReferences();
        examination.setId(811L);
        datasetAttributes.setString(Tag.StudyInstanceUID, VR.UI, virtualStudy);
        Attributes referencedStudyItem = datasetAttributes.getSequence(Tag.ReferencedFrameOfReferenceSequence).get(0)
                .getSequence(Tag.RTReferencedStudySequence).get(0);
        referencedStudyItem.setString(Tag.ReferencedSOPInstanceUID, VR.UI, virtualStudy);
        referencedStudyItem.getSequence(Tag.RTReferencedSeriesSequence).get(0)
                .setString(Tag.SeriesInstanceUID, VR.UI, virtualSeries);
        Subject subject = examination.getSubject();
        subject.setName("subject-name");
        when(examinationRepository.findById(811L)).thenReturn(Optional.of(examination));
        when(subjectRepository.findById(SUBJECT_ID)).thenReturn(Optional.of(subject));
        when(studyInstanceUIDHandler.findStudyInstanceUIDFromCacheOrDatabase(virtualStudy)).thenReturn(STUDY_INSTANCE_UID);
        when(seriesInstanceUIDHandler.resolveSeriesInstanceUID(virtualSeries)).thenReturn(SERIES_INSTANCE_UID);
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name())).thenReturn(true);
        when(datasetService.create(any())).thenAnswer(invocation -> invocation.getArgument(0));
        try (MockedStatic<KeycloakUtil> keycloakUtilMock = Mockito.mockStatic(KeycloakUtil.class)) {
            keycloakUtilMock.when(KeycloakUtil::getTokenUserId).thenReturn(USER_ID);
            assertTrue(dicomSEGAndSRImporterService.importDicomSEGAndSR(metaInformationAttributes, datasetAttributes,
                    STOWRSMultipartRequestFilter.DICOM_MODALITY_RTSTRUCT, false));
        }
        assertEquals(STUDY_INSTANCE_UID, datasetAttributes.getString(Tag.StudyInstanceUID));
        assertEquals("subject-name", datasetAttributes.getString(Tag.PatientName));
        assertEquals(STUDY_INSTANCE_UID, referencedStudyItem.getString(Tag.ReferencedSOPInstanceUID));
        assertEquals(SERIES_INSTANCE_UID, referencedStudyItem.getSequence(Tag.RTReferencedSeriesSequence).get(0)
                .getString(Tag.SeriesInstanceUID));
        verify(datasetService).create(any());
    }

    @Test
    public void importDicomRTStructWithoutRtReferencedStudySequence() throws Exception {
        wireSourceDatasetAndOhifRtStructReferencesDirectSeries();
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name())).thenReturn(true);
        when(datasetService.create(any())).thenAnswer(invocation -> invocation.getArgument(0));
        try (MockedStatic<KeycloakUtil> keycloakUtilMock = Mockito.mockStatic(KeycloakUtil.class)) {
            keycloakUtilMock.when(KeycloakUtil::getTokenUserId).thenReturn(USER_ID);
            boolean result = dicomSEGAndSRImporterService.importDicomSEGAndSR(metaInformationAttributes, datasetAttributes,
                    STOWRSMultipartRequestFilter.DICOM_MODALITY_RTSTRUCT, true);
            assertTrue(result);
        }
        verify(datasetService).create(any());
    }

    @Test
    public void importDicomRTStructFromRoiContourContourImageSequenceOnly() throws Exception {
        wireSourceDatasetAndOhifRtStructReferencesRoiContoursOnly();
        when(datasetSecurityService.hasRightOnStudy(STUDY_ID, StudyUserRight.CAN_ANNOTATE.name())).thenReturn(true);
        when(datasetService.create(any())).thenAnswer(invocation -> invocation.getArgument(0));
        try (MockedStatic<KeycloakUtil> keycloakUtilMock = Mockito.mockStatic(KeycloakUtil.class)) {
            keycloakUtilMock.when(KeycloakUtil::getTokenUserId).thenReturn(USER_ID);
            boolean result = dicomSEGAndSRImporterService.importDicomSEGAndSR(metaInformationAttributes, datasetAttributes,
                    STOWRSMultipartRequestFilter.DICOM_MODALITY_RTSTRUCT, true);
            assertTrue(result);
        }
        verify(datasetService).create(any());
    }

    private void wireSourceDatasetAndSegReferences() {
        Subject subject = new Subject();
        subject.setId(SUBJECT_ID);
        examination.setSubject(subject);

        DatasetFile file = new DatasetFile();
        file.setPacs(true);
        file.setPath("pacs/" + STUDY_INSTANCE_UID + "/" + SERIES_INSTANCE_UID + "/" + SOP_INSTANCE_UID);
        DatasetExpression expression = new DatasetExpression();
        expression.setDatasetExpressionFormat(DatasetExpressionFormat.DICOM);
        expression.setDatasetFiles(new ArrayList<>(List.of(file)));
        MrDataset sourceDataset = new MrDataset();
        sourceDataset.setDatasetExpressions(new ArrayList<>(List.of(expression)));
        MrDatasetAcquisition acquisition = new MrDatasetAcquisition();
        acquisition.setDatasets(new ArrayList<>(List.of(sourceDataset)));
        sourceDataset.setDatasetAcquisition(acquisition);
        examination.setDatasetAcquisitions(new ArrayList<>(List.of(acquisition)));

        // DICOM SEG: ReferencedSeriesSequence -> ReferencedInstanceSequence, matching the source file UIDs
        Attributes instanceItem = new Attributes();
        instanceItem.setString(Tag.ReferencedSOPInstanceUID, VR.UI, SOP_INSTANCE_UID);
        Attributes seriesItem = new Attributes();
        seriesItem.setString(Tag.SeriesInstanceUID, VR.UI, SERIES_INSTANCE_UID);
        Sequence referencedInstanceSequence = seriesItem.newSequence(Tag.ReferencedInstanceSequence, 1);
        referencedInstanceSequence.add(instanceItem);
        Sequence referencedSeriesSequence = datasetAttributes.newSequence(Tag.ReferencedSeriesSequence, 1);
        referencedSeriesSequence.add(seriesItem);
    }

    private void wireSourceDatasetAndRtStructReferences() {
        wireSourceDatasetAndSegReferences();
        datasetAttributes.setString(Tag.Modality, VR.CS, STOWRSMultipartRequestFilter.DICOM_MODALITY_RTSTRUCT);
        datasetAttributes.remove(Tag.ReferencedSeriesSequence);

        Attributes contourItem = new Attributes();
        contourItem.setString(Tag.ReferencedSOPInstanceUID, VR.UI, SOP_INSTANCE_UID);

        Attributes rtReferencedSeriesItem = new Attributes();
        rtReferencedSeriesItem.setString(Tag.SeriesInstanceUID, VR.UI, SERIES_INSTANCE_UID);
        Sequence contourImageSequence = rtReferencedSeriesItem.newSequence(Tag.ContourImageSequence, 1);
        contourImageSequence.add(contourItem);

        Attributes rtReferencedStudyItem = new Attributes();
        Sequence rtReferencedSeriesSequence = rtReferencedStudyItem.newSequence(Tag.RTReferencedSeriesSequence, 1);
        rtReferencedSeriesSequence.add(rtReferencedSeriesItem);

        Attributes frameOfReferenceItem = new Attributes();
        Sequence rtReferencedStudySequence = frameOfReferenceItem.newSequence(Tag.RTReferencedStudySequence, 1);
        rtReferencedStudySequence.add(rtReferencedStudyItem);

        Sequence referencedFrameOfReferenceSequence = datasetAttributes.newSequence(Tag.ReferencedFrameOfReferenceSequence,
                1);
        referencedFrameOfReferenceSequence.add(frameOfReferenceItem);
    }

    /**
     * OHIF export: RT Referenced Series under Referenced Frame of Reference, without RT Referenced Study.
     */
    private void wireSourceDatasetAndOhifRtStructReferencesDirectSeries() {
        wireSourceDatasetAndSegReferences();
        datasetAttributes.setString(Tag.Modality, VR.CS, STOWRSMultipartRequestFilter.DICOM_MODALITY_RTSTRUCT);
        datasetAttributes.remove(Tag.ReferencedSeriesSequence);

        Attributes contourItem = new Attributes();
        contourItem.setString(Tag.ReferencedSOPInstanceUID, VR.UI, SOP_INSTANCE_UID);

        Attributes rtReferencedSeriesItem = new Attributes();
        rtReferencedSeriesItem.setString(Tag.SeriesInstanceUID, VR.UI, SERIES_INSTANCE_UID);
        Sequence contourImageSequence = rtReferencedSeriesItem.newSequence(Tag.ContourImageSequence, 1);
        contourImageSequence.add(contourItem);

        Attributes frameOfReferenceItem = new Attributes();
        frameOfReferenceItem.setString(Tag.FrameOfReferenceUID, VR.UI, "1.2.3.4.5");
        Sequence rtReferencedSeriesSequence = frameOfReferenceItem.newSequence(Tag.RTReferencedSeriesSequence, 1);
        rtReferencedSeriesSequence.add(rtReferencedSeriesItem);

        Sequence referencedFrameOfReferenceSequence = datasetAttributes.newSequence(Tag.ReferencedFrameOfReferenceSequence, 1);
        referencedFrameOfReferenceSequence.add(frameOfReferenceItem);
    }

    /**
     * OHIF export: only contour image references nested under ROI Contour Sequence.
     */
    private void wireSourceDatasetAndOhifRtStructReferencesRoiContoursOnly() {
        Subject subject = new Subject();
        subject.setId(SUBJECT_ID);
        examination.setSubject(subject);

        DatasetFile file = new DatasetFile();
        file.setPacs(true);
        file.setPath("pacs/" + STUDY_INSTANCE_UID + "/" + SERIES_INSTANCE_UID + "/" + SOP_INSTANCE_UID);
        DatasetExpression expression = new DatasetExpression();
        expression.setDatasetExpressionFormat(DatasetExpressionFormat.DICOM);
        expression.setDatasetFiles(new ArrayList<>(List.of(file)));
        MrDataset sourceDataset = new MrDataset();
        sourceDataset.setDatasetExpressions(new ArrayList<>(List.of(expression)));
        MrDatasetAcquisition acquisition = new MrDatasetAcquisition();
        acquisition.setDatasets(new ArrayList<>(List.of(sourceDataset)));
        sourceDataset.setDatasetAcquisition(acquisition);
        examination.setDatasetAcquisitions(new ArrayList<>(List.of(acquisition)));

        datasetAttributes.setString(Tag.Modality, VR.CS, STOWRSMultipartRequestFilter.DICOM_MODALITY_RTSTRUCT);

        Attributes contourImageItem = new Attributes();
        contourImageItem.setString(Tag.ReferencedSOPInstanceUID, VR.UI, SOP_INSTANCE_UID);

        Attributes contourGeometryItem = new Attributes();
        contourGeometryItem.newSequence(Tag.ContourImageSequence, 1).add(contourImageItem);

        Attributes roiContourItem = new Attributes();
        roiContourItem.newSequence(Tag.ContourSequence, 1).add(contourGeometryItem);

        datasetAttributes.newSequence(Tag.ROIContourSequence, 1).add(roiContourItem);

        Attributes frameOfReferenceItem = new Attributes();
        frameOfReferenceItem.setString(Tag.FrameOfReferenceUID, VR.UI, "1.2.3.4.5");
        datasetAttributes.newSequence(Tag.ReferencedFrameOfReferenceSequence, 1).add(frameOfReferenceItem);
    }

}
