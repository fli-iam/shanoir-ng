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

import java.io.IOException;
import java.net.MalformedURLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.apache.solr.client.solrj.SolrServerException;
import org.dcm4che3.data.Attributes;
import org.dcm4che3.data.Sequence;
import org.dcm4che3.data.Tag;
import org.dcm4che3.data.VR;
import org.shanoir.ng.dataset.modality.MeasurementDataset;
import org.shanoir.ng.dataset.modality.RtDataset;
import org.shanoir.ng.dataset.modality.SegmentationDataset;
import org.shanoir.ng.dataset.model.CardinalityOfRelatedSubjects;
import org.shanoir.ng.dataset.model.Dataset;
import org.shanoir.ng.dataset.model.DatasetExpression;
import org.shanoir.ng.dataset.model.DatasetExpressionFormat;
import org.shanoir.ng.dataset.model.DatasetMetadata;
import org.shanoir.ng.dataset.model.DatasetModalityType;
import org.shanoir.ng.dataset.security.DatasetSecurityService;
import org.shanoir.ng.dataset.service.DatasetService;
import org.shanoir.ng.datasetacquisition.model.DatasetAcquisition;
import org.shanoir.ng.datasetacquisition.model.ct.CtDatasetAcquisition;
import org.shanoir.ng.datasetacquisition.model.mr.MrDatasetAcquisition;
import org.shanoir.ng.datasetacquisition.model.pet.PetDatasetAcquisition;
import org.shanoir.ng.datasetacquisition.model.xa.XaDatasetAcquisition;
import org.shanoir.ng.datasetfile.DatasetFile;
import org.shanoir.ng.dicom.web.STOWRSMultipartRequestFilter;
import org.shanoir.ng.dicom.web.SeriesInstanceUIDHandler;
import org.shanoir.ng.dicom.web.StudyInstanceUIDAndSubjectNameHandler;
import org.shanoir.ng.examination.model.Examination;
import org.shanoir.ng.examination.repository.ExaminationRepository;
import org.shanoir.ng.shared.exception.ErrorModel;
import org.shanoir.ng.shared.exception.RestServiceException;
import org.shanoir.ng.shared.exception.ShanoirException;
import org.shanoir.ng.shared.model.Subject;
import org.shanoir.ng.shared.repository.SubjectRepository;
import org.shanoir.ng.shared.security.rights.StudyUserRight;
import org.shanoir.ng.solr.service.SolrService;
import org.shanoir.ng.utils.KeycloakUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * This class imports the measurements of the ohif-viewer, that are
 * send as DICOM SR Structured Report. It modifies the by the OHIF
 * viewer created DICOM SR to correspond to shanoir needs, creates
 * the dataset in the database and sends the dicom file to the pacs.
 *
 * The import only happens in the servers memory, as the structured
 * reports are very small memory footprint objects and as this avoids
 * us any implication of MS Import in this special case.
 *
 * @author mkain
 *
 */
@Service
public class DicomSEGAndSRImporterService {

    private static final Logger LOG = LoggerFactory.getLogger(DicomSEGAndSRImporterService.class);

    private static final String IMAGING_MEASUREMENT_REPORT = "Imaging Measurement Report";

    private static final String MISSING_DICOMWEB_IMPORT_RIGHT_ERROR = "Missing DICOMWeb importation rights on study, import refused: ";

    @Autowired
    private ExaminationRepository examinationRepository;

    @Autowired
    private SolrService solrService;

    @Autowired
    @Lazy
    private DatasetService datasetService;

    @Autowired
    private DatasetSecurityService datasetSecurityService;

    @Autowired
    private SubjectRepository subjectRepository;

    @Autowired
    private StudyInstanceUIDAndSubjectNameHandler studyInstanceUIDHandler;

    @Autowired
    private SeriesInstanceUIDHandler seriesInstanceUIDHandler;

    @Autowired
    private DicomImporterService dicomImporterService;

    @Transactional
    public boolean importDicomSEGAndSR(Attributes metaInformationAttributes, Attributes datasetAttributes, String modality, boolean nonOhifRequest) throws RestServiceException {
        // Retrieve examination; adjust datasetAttributes if received from OHIF
        String studyInstanceUID = datasetAttributes.getString(Tag.StudyInstanceUID);
        Examination examination = nonOhifRequest
                ? examinationRepository.findByStudyInstanceUID(studyInstanceUID).orElse(null)
                : modifyDicom(datasetAttributes, modality);
        if (examination == null) {
            LOG.error("Error: importDicomSEGAndSR: examination not found for StudyInstanceUID: {}", studyInstanceUID);
            return false;
        }
        boolean canAnnotate = datasetSecurityService.hasRightOnStudy(examination.getStudyId(), StudyUserRight.CAN_ANNOTATE.name());
        boolean canImport = datasetSecurityService.hasRightOnStudy(examination.getStudyId(), StudyUserRight.CAN_IMPORT.name());
        boolean canAdministrate = datasetSecurityService.hasRightOnStudy(examination.getStudyId(), StudyUserRight.CAN_ADMINISTRATE.name());
        if (!canAnnotate && !canImport && !canAdministrate) {
            LOG.error("User {} misses DICOMWeb importation rights on study with ID: {}, import refused.",
                    KeycloakUtil.getTokenUserName(), examination.getStudyId());
            throw new RestServiceException(
                    new ErrorModel(HttpStatus.FORBIDDEN.value(), MISSING_DICOMWEB_IMPORT_RIGHT_ERROR + examination.getStudyId(), null));
        }

        // Find related dataset
        Dataset dataset = findDataset(examination, datasetAttributes, modality);
        if (dataset == null) {
            LOG.error("Error: importDicomSEGAndSR: source dataset could not be found.");
            return false;
        }
        try {
            // Sent first: a PACS failure must not leave a dataset that points to nothing.
            dicomImporterService.sendToPacs(metaInformationAttributes, datasetAttributes);
            createDataset(modality, examination, dataset, datasetAttributes, canAnnotate);
        } catch (Exception e) {
            LOG.error("Error during import of DICOM SEG/SR.", e);
            return false;
        }
        return true;
    }

    /**
     * Whether a SR or SEG is an annotation of a dataset, that must be linked to it
     * by this service: every object of the viewer is, and so is any other that names
     * the series it was made from. A SR or SEG that names none, e.g. a radiation dose
     * report, has nothing to be linked to and follows the same path as the other
     * modalities.
     */
    public boolean needsSourceDataset(Attributes datasetAttributes, boolean nonOhifRequest) {
        String studyInstanceUID = datasetAttributes.getString(Tag.StudyInstanceUID);
        boolean fromOhif = !nonOhifRequest && studyInstanceUID != null
                && studyInstanceUID.contains(StudyInstanceUIDAndSubjectNameHandler.PREFIX);
        return fromOhif || referencesSourceDataset(datasetAttributes);
    }

    private static boolean referencesSourceDataset(Attributes datasetAttributes) {
        Sequence evidenceSequence = datasetAttributes.getSequence(Tag.CurrentRequestedProcedureEvidenceSequence);
        if (evidenceSequence != null) {
            for (Attributes itemEvidenceSequence : evidenceSequence) {
                Sequence seriesSequence = itemEvidenceSequence.getSequence(Tag.ReferencedSeriesSequence);
                if (seriesSequence != null && !seriesSequence.isEmpty()) {
                    return true;
                }
            }
            return false;
        }
        Sequence referencedSeriesSequence = datasetAttributes.getSequence(Tag.ReferencedSeriesSequence);
        return referencedSeriesSequence != null && !referencedSeriesSequence.isEmpty();
    }

    /**
     * This method replaces values of dicom tags within the DICOM SR file
     * and searches the corresponding examination and returns it:
     * - use user name as person name, who created the measurement
     * - replace with correct study instance UID from pacs for correct storage
     * - add subject name according to shanoir, as viewer sends a strange P-000001
     * - replace virtual series UIDs in source series references with the real
     *   SeriesInstanceUIDs from pacs, for correct storage and dataset lookup.
     *
     * Note: the approach to replace the newly created SeriesInstanceUID
     * with the referenced SeriesInstanceUID, available via CurrentRequested-
     * ProcedureEvidenceSequence -> ReferencedSeriesSequence -> SeriesInstanceUID
     * did not work to get it displayed correctly in the viewer, but lead even to
     * an error in the viewer.
     *
     * @param datasetAttributes
     * @param modality
     */
    private Examination modifyDicom(Attributes datasetAttributes, String modality) {
        String studyInstanceUID = datasetAttributes.getString(Tag.StudyInstanceUID);
        Examination examination = null;
        if (studyInstanceUID.contains(StudyInstanceUIDAndSubjectNameHandler.PREFIX)) {
            try {
                Long examinationID = Long.valueOf(studyInstanceUID.substring(StudyInstanceUIDAndSubjectNameHandler.PREFIX.length()));
                examination = examinationRepository.findById(examinationID).orElseThrow();
                // replace artificial examinationUID with real StudyInstanceUID in DICOM server
                String studyInstanceUIDPACS = studyInstanceUIDHandler.findStudyInstanceUIDFromCacheOrDatabase(studyInstanceUID);
                datasetAttributes.setString(Tag.StudyInstanceUID, VR.UI, studyInstanceUIDPACS);
                // replace subject name, that is sent by the viewer wrongly with P-0000001 etc.
                Optional<Subject> subjectOpt = subjectRepository.findById(examination.getSubject().getId());
                String subjectName = "error_subject_name_not_found_in_db";
                if (subjectOpt.isPresent()) {
                    subjectName = subjectOpt.get().getName();
                }
                datasetAttributes.setString(Tag.PatientName, VR.PN, subjectName);
                datasetAttributes.setString(Tag.PatientID, VR.LO, subjectName);
            } catch (NumberFormatException e) {
                examination = examinationRepository.findByStudyInstanceUID(studyInstanceUID).orElseThrow();
            }
        } else {
            examination = examinationRepository.findByStudyInstanceUID(studyInstanceUID).orElseThrow();
        }
        if (!STOWRSMultipartRequestFilter.DICOM_MODALITY_RTSTRUCT.equals(modality)) {
            // set user name, as person, who created the measurement/segmentation
            final String userName = KeycloakUtil.getTokenUserName();
            datasetAttributes.setString(Tag.PersonName, VR.PN, userName);
            // set as well person observer name in content sequence
            Sequence contentSequence = datasetAttributes.getSequence(Tag.ContentSequence);
            if (contentSequence != null && contentSequence.size() > 1) {
                Attributes itemContentSequence = contentSequence.get(1);
                itemContentSequence.setString(Tag.PersonName, VR.PN, userName);
            }
        }
        // the viewer only knows virtual series UIDs (acquisitionUID/datasetUID)
        // and references the source series with them: replace with the real
        // SeriesInstanceUIDs, as in the PACS, before storage and dataset lookup
        resolveVirtualSeriesReferences(datasetAttributes, modality);
        return examination;
    }

    /**
     * A measurement dataset is related to the dataset, that has been annotated.
     * We use the information in the DICOM SR object to find the correct dataset
     * in shanoir database using studyInstanceUID, seriesInstanceUID and SOPInstanceUID.
     *
     * @param datasetAttributes
     * @return
     */
    private Dataset findDataset(Examination examination, Attributes datasetAttributes, String modality) {
        String studyInstanceUID = datasetAttributes.getString(Tag.StudyInstanceUID);
        String seriesInstanceUID = null;
        String sOPInstanceUID = null;
        // DICOM SR: use CurrentRequestedProcedureEvidenceSequence
        Sequence evidenceSequence = datasetAttributes.getSequence(Tag.CurrentRequestedProcedureEvidenceSequence);
        if (evidenceSequence != null) {
            Attributes itemEvidenceSequence = evidenceSequence.get(0);
            if (itemEvidenceSequence == null) {
                LOG.error("Error: missing sequences/attributes CurrentRequestedProcedureEvidenceSequence in DICOM SR.");
                return null;
            }
            Sequence seriesSequence = itemEvidenceSequence.getSequence(Tag.ReferencedSeriesSequence);
            if (seriesSequence != null) {
                Attributes itemSeriesSequence = seriesSequence.get(0);
                if (itemEvidenceSequence != null) {
                    Sequence sOPSequence = itemSeriesSequence.getSequence(Tag.ReferencedSOPSequence);
                    if (sOPSequence != null) {
                        Attributes itemSOPSequence = sOPSequence.get(0);
                        seriesInstanceUID = itemSeriesSequence.getString(Tag.SeriesInstanceUID);
                        sOPInstanceUID = itemSOPSequence.getString(Tag.ReferencedSOPInstanceUID);
                    }
                }
            }
        } else if (isRtStructModality(modality, datasetAttributes)) {
            // RTSTRUCT from OHIF: Referenced Frame of Reference -> RT Referenced Series -> Contour Image
            String[] rtReference = extractRtStructSourceReference(datasetAttributes);
            if (rtReference == null) {
                return null;
            }
            seriesInstanceUID = rtReference[0];
            sOPInstanceUID = rtReference[1];
        } else {
            // DICOM SEG: use ReferencedSeriesSequence (STOW modality param is SEG; Modality tag may be absent)
            Sequence referencedSeriesSequence = datasetAttributes.getSequence(Tag.ReferencedSeriesSequence);
            if (referencedSeriesSequence == null) {
                LOG.error("Error: missing sequences/attributes ReferencedSeriesSequence in DICOM SEG.");
                return null;
            }
            Attributes itemReferencedSeriesSequence = referencedSeriesSequence.get(0);
            if (itemReferencedSeriesSequence == null) {
                LOG.error("Error: missing sequences/attributes itemReferencedSeriesSequence in DICOM SEG.");
                return null;
            }
            seriesInstanceUID = itemReferencedSeriesSequence.getString(Tag.SeriesInstanceUID);
            Sequence referencedInstanceSequence = itemReferencedSeriesSequence.getSequence(Tag.ReferencedInstanceSequence);
            if (referencedInstanceSequence == null) {
                LOG.error("Error: missing sequences/attributes ReferencedInstanceSequence in DICOM SEG.");
                return null;
            }
            Attributes itemReferencedInstanceSequence = referencedInstanceSequence.get(0);
            if (itemReferencedInstanceSequence == null) {
                LOG.error("Error: missing sequences/attributes itemReferencedInstanceSequence in DICOM SEG.");
                return null;
            }
            sOPInstanceUID = itemReferencedInstanceSequence.getString(Tag.ReferencedSOPInstanceUID);
        }
        return findDatasetByUIDs(examination, studyInstanceUID, seriesInstanceUID, sOPInstanceUID);
    }

    private boolean isRtStructModality(String modality, Attributes datasetAttributes) {
        return STOWRSMultipartRequestFilter.DICOM_MODALITY_RTSTRUCT.equals(modality)
                || STOWRSMultipartRequestFilter.DICOM_MODALITY_RTSTRUCT.equals(datasetAttributes.getString(Tag.Modality));
    }

    /**
     * Replaces each virtual series UID (acquisitionUID/datasetUID), referenced
     * as source series by a DICOM SEG or SR created in the viewer, with the
     * real SeriesInstanceUID in the PACS.
     *
     * @param datasetAttributes
     * @param modality
     */
    private void resolveVirtualSeriesReferences(Attributes datasetAttributes, String modality) {
        if (STOWRSMultipartRequestFilter.DICOM_MODALITY_SEG.equals(modality)) {
            // DICOM SEG: ReferencedSeriesSequence on top level
            resolveVirtualSeriesReferences(datasetAttributes.getSequence(Tag.ReferencedSeriesSequence));
        } else if (STOWRSMultipartRequestFilter.DICOM_MODALITY_RTSTRUCT.equals(modality)) {
            resolveVirtualSeriesReferencesInRtStruct(datasetAttributes);
        } else {
            // DICOM SR: CurrentRequestedProcedureEvidenceSequence -> ReferencedSeriesSequence
            Sequence evidenceSequence = datasetAttributes.getSequence(Tag.CurrentRequestedProcedureEvidenceSequence);
            if (evidenceSequence != null) {
                for (Attributes itemEvidenceSequence : evidenceSequence) {
                    resolveVirtualSeriesReferences(itemEvidenceSequence.getSequence(Tag.ReferencedSeriesSequence));
                }
            }
        }
    }

    private void resolveVirtualSeriesReferences(Sequence referencedSeriesSequence) {
        if (referencedSeriesSequence == null) {
            return;
        }
        for (Attributes itemReferencedSeriesSequence : referencedSeriesSequence) {
            String seriesInstanceUID = itemReferencedSeriesSequence.getString(Tag.SeriesInstanceUID);
            String realSeriesInstanceUID = seriesInstanceUIDHandler.resolveSeriesInstanceUID(seriesInstanceUID);
            if (realSeriesInstanceUID != null && !realSeriesInstanceUID.equals(seriesInstanceUID)) {
                itemReferencedSeriesSequence.setString(Tag.SeriesInstanceUID, VR.UI, realSeriesInstanceUID);
            }
        }
    }

    private void resolveVirtualSeriesReferencesInRtStruct(Attributes datasetAttributes) {
        Sequence referencedFrameOfReferenceSequence = datasetAttributes.getSequence(Tag.ReferencedFrameOfReferenceSequence);
        if (referencedFrameOfReferenceSequence == null) {
            return;
        }
        for (Attributes frameOfReferenceItem : referencedFrameOfReferenceSequence) {
            Sequence rtReferencedStudySequence = frameOfReferenceItem.getSequence(Tag.RTReferencedStudySequence);
            if (rtReferencedStudySequence != null) {
                for (Attributes rtReferencedStudyItem : rtReferencedStudySequence) {
                    // the referenced study is the virtual examination UID of the viewer as well
                    String referencedStudyUID = rtReferencedStudyItem.getString(Tag.ReferencedSOPInstanceUID);
                    if (referencedStudyUID != null
                            && referencedStudyUID.startsWith(StudyInstanceUIDAndSubjectNameHandler.PREFIX)) {
                        rtReferencedStudyItem.setString(Tag.ReferencedSOPInstanceUID, VR.UI,
                                datasetAttributes.getString(Tag.StudyInstanceUID));
                    }
                    resolveVirtualSeriesReferences(rtReferencedStudyItem.getSequence(Tag.RTReferencedSeriesSequence));
                }
            }
            // OHIF export may attach RT Referenced Series directly under Referenced Frame of Reference
            resolveVirtualSeriesReferences(frameOfReferenceItem.getSequence(Tag.RTReferencedSeriesSequence));
        }
    }

    /**
     * @return [seriesInstanceUID, sopInstanceUID] of the contoured source series; series may be null if only SOP refs exist
     */
    private String[] extractRtStructSourceReference(Attributes datasetAttributes) {
        Sequence referencedFrameOfReferenceSequence = datasetAttributes.getSequence(Tag.ReferencedFrameOfReferenceSequence);
        if (referencedFrameOfReferenceSequence == null || referencedFrameOfReferenceSequence.isEmpty()) {
            LOG.error("Error: missing ReferencedFrameOfReferenceSequence in DICOM RTSTRUCT.");
            return null;
        }
        for (Attributes frameOfReferenceItem : referencedFrameOfReferenceSequence) {
            String[] fromStudyChain = extractRtStructReferenceFromFrameOfReferenceItem(frameOfReferenceItem);
            if (fromStudyChain != null) {
                return fromStudyChain;
            }
            String[] fromDirectSeries = extractRtStructReferenceFromRtReferencedSeriesSequence(
                    frameOfReferenceItem.getSequence(Tag.RTReferencedSeriesSequence));
            if (fromDirectSeries != null) {
                return fromDirectSeries;
            }
        }
        String sopInstanceUID = findFirstReferencedSopInContourImageSequences(datasetAttributes);
        if (sopInstanceUID != null) {
            LOG.debug("RTSTRUCT: resolved source SOP {} from ContourImageSequence (no RT Referenced Study/Series chain).",
                    sopInstanceUID);
            return new String[] {null, sopInstanceUID};
        }
        LOG.error("Error: could not resolve source series/SOP reference in DICOM RTSTRUCT.");
        return null;
    }

    private String[] extractRtStructReferenceFromFrameOfReferenceItem(Attributes frameOfReferenceItem) {
        Sequence rtReferencedStudySequence = frameOfReferenceItem.getSequence(Tag.RTReferencedStudySequence);
        if (rtReferencedStudySequence == null || rtReferencedStudySequence.isEmpty()) {
            return null;
        }
        Attributes rtReferencedStudyItem = rtReferencedStudySequence.get(0);
        return extractRtStructReferenceFromRtReferencedSeriesSequence(
                rtReferencedStudyItem.getSequence(Tag.RTReferencedSeriesSequence));
    }

    private String[] extractRtStructReferenceFromRtReferencedSeriesSequence(Sequence rtReferencedSeriesSequence) {
        if (rtReferencedSeriesSequence == null || rtReferencedSeriesSequence.isEmpty()) {
            return null;
        }
        Attributes rtReferencedSeriesItem = rtReferencedSeriesSequence.get(0);
        String seriesInstanceUID = rtReferencedSeriesItem.getString(Tag.SeriesInstanceUID);
        String sopInstanceUID = firstReferencedSopInstanceUid(rtReferencedSeriesItem.getSequence(Tag.ContourImageSequence));
        if (sopInstanceUID == null) {
            return null;
        }
        return new String[] {seriesInstanceUID, sopInstanceUID};
    }

    private String firstReferencedSopInstanceUid(Sequence contourImageSequence) {
        if (contourImageSequence == null || contourImageSequence.isEmpty()) {
            return null;
        }
        String sopInstanceUID = contourImageSequence.get(0).getString(Tag.ReferencedSOPInstanceUID);
        if (sopInstanceUID == null || sopInstanceUID.isEmpty()) {
            return null;
        }
        return sopInstanceUID;
    }

    /**
     * OHIF-authored RTSTRUCT may only reference source instances inside ROI contour sequences.
     */
    private String findFirstReferencedSopInContourImageSequences(Attributes datasetAttributes) {
        return findFirstReferencedSopInContourImageSequencesRecursive(datasetAttributes);
    }

    private String findFirstReferencedSopInContourImageSequencesRecursive(Attributes datasetAttributes) {
        String sop = firstReferencedSopInstanceUid(datasetAttributes.getSequence(Tag.ContourImageSequence));
        if (sop != null) {
            return sop;
        }
        for (int tag : datasetAttributes.tags()) {
            if (datasetAttributes.getVR(tag) != VR.SQ) {
                continue;
            }
            Sequence sequence = datasetAttributes.getSequence(tag);
            if (sequence == null) {
                continue;
            }
            for (Attributes item : sequence) {
                sop = findFirstReferencedSopInContourImageSequencesRecursive(item);
                if (sop != null) {
                    return sop;
                }
            }
        }
        return null;
    }

    /**
     * Find origin dataset using the 3 UIDs in dataset_file.path attribute.
     *
     * @param examination
     * @param studyInstanceUID
     * @param seriesInstanceUID
     * @param sOPInstanceUID
     * @return
     */
    private Dataset findDatasetByUIDs(Examination examination, String studyInstanceUID, String seriesInstanceUID, String sOPInstanceUID) {
        List<DatasetAcquisition> acquisitions = examination.getDatasetAcquisitions();
        for (DatasetAcquisition acquisition : acquisitions) {
            if (acquisition instanceof MrDatasetAcquisition
                    || acquisition instanceof CtDatasetAcquisition
                    || acquisition instanceof PetDatasetAcquisition
                    || acquisition instanceof XaDatasetAcquisition) {
                List<Dataset> datasets = acquisition.getDatasets();
                for (Dataset dataset : datasets) {
                    List<DatasetExpression> expressions = dataset.getDatasetExpressions();
                    for (DatasetExpression expression : expressions) {
                        // only DICOM is of interest here
                        if (expression.getDatasetExpressionFormat().equals(DatasetExpressionFormat.DICOM)) {
                            List<DatasetFile> files = expression.getDatasetFiles();
                            for (DatasetFile file : files) {
                                if (file.isPacs()) {
                                    String path = file.getPath();
                                    if (!path.contains(studyInstanceUID) || !path.contains(sOPInstanceUID)) {
                                        continue;
                                    }
                                    if (seriesInstanceUID == null || path.contains(seriesInstanceUID)) {
                                        return dataset;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        LOG.error("Error: dataset could not be found with UIDs from DICOM SEG, SR or RTSTRUCT.");
        return null;
    }

    /**
     * Create the dataset in the database.
     *
     * @param examination
     * @param dataset
     * @param datasetAttributes
     * @param canAnnotate whether the importing user holds the CAN_ANNOTATE right
     * @throws MalformedURLException
     * @throws ShanoirException
     */
    private void createDataset(String modality, Examination examination, Dataset dataset, Attributes datasetAttributes, boolean canAnnotate) throws MalformedURLException, IOException, SolrServerException, ShanoirException {
        Dataset newMsOrSegDataset = null;
        if (STOWRSMultipartRequestFilter.DICOM_MODALITY_SEG.equals(modality)) {
            newMsOrSegDataset = new SegmentationDataset();
        } else if (STOWRSMultipartRequestFilter.DICOM_MODALITY_RTSTRUCT.equals(modality)) {
            newMsOrSegDataset = new RtDataset();
        } else {
            newMsOrSegDataset = new MeasurementDataset();
        }
        // keep link to original dataset
        newMsOrSegDataset.setReferencedDatasetForSuperimposition(dataset);
        newMsOrSegDataset.setStudyId(examination.getStudyId());
        newMsOrSegDataset.setSubjectId(examination.getSubject().getId());
        newMsOrSegDataset.setCreationDate(LocalDate.now());
        // record the annotator as owner, but only when imported with the CAN_ANNOTATE right
        if (canAnnotate) {
            newMsOrSegDataset.setUserId(KeycloakUtil.getTokenUserId());
        }
        // for rights check: keep link to original acquisition
        newMsOrSegDataset.setDatasetAcquisition(dataset.getDatasetAcquisition());
        DatasetModalityType sourceModality = dataset.getOriginMetadata() != null
                ? dataset.getOriginMetadata().getDatasetModalityType()
                : null;
        createMetadata(datasetAttributes, sourceModality, newMsOrSegDataset);
        dicomImporterService.manageDatasetExpression(datasetAttributes, newMsOrSegDataset);
        Dataset createdDataset = datasetService.create(newMsOrSegDataset);
        solrService.indexDataset(createdDataset.getId());
    }

    /**
     * This method extracts important data, that could later be stored even
     * inside shanoir-database, to optimize mass data export of all measurements
     * e.g. for one study. This code works and has been tested to access the most
     * important measurement attributes and was hard to construct. Even if currently
     * not used, we keep it for a very high later usage.
     *
     * @param datasetAttributes
     * @param dataset
     */
    private void createMetadata(Attributes datasetAttributes, DatasetModalityType modalityType, Dataset dataset) {
        DatasetMetadata originMetadata = new DatasetMetadata();
        String reportName = datasetAttributes.getString(Tag.SeriesDescription);
        if (reportName == null || reportName.isEmpty()) {
            originMetadata.setName(IMAGING_MEASUREMENT_REPORT);
        } else {
            originMetadata.setName(reportName);
        }
        originMetadata.setDatasetModalityType(modalityType);
        originMetadata.setCardinalityOfRelatedSubjects(CardinalityOfRelatedSubjects.SINGLE_SUBJECT_DATASET);
        dataset.setOriginMetadata(originMetadata);
        dataset.setUpdatedMetadata(originMetadata);
        Sequence contentSequence = datasetAttributes.getSequence(Tag.ContentSequence);
        if (contentSequence != null && contentSequence.size() >= 5) {
            Attributes contentSequenceAttributes = contentSequence.get(4);
            if (contentSequenceAttributes != null) {
                // level of imaging measurements
                Sequence imagingMeasurementsSequence = contentSequenceAttributes.getSequence(Tag.ContentSequence);
                if (imagingMeasurementsSequence != null) {
                    Attributes imagingMeasurementsAttributes = imagingMeasurementsSequence.get(0);
                    if (imagingMeasurementsAttributes != null) {
                        // level of measurement group
                        Sequence measurementGroupSequence = imagingMeasurementsAttributes.getSequence(Tag.ContentSequence);
                        if (measurementGroupSequence != null) {
                            // get tracking identifier
                            Attributes measurementGroupAttributes = measurementGroupSequence.get(0);
                            if (measurementGroupAttributes != null) {
                                String trackingIdentifier = measurementGroupAttributes.getString(Tag.TextValue);
                                if (trackingIdentifier != null && !trackingIdentifier.isEmpty()) {
                                    String trackingIdentifierType = trackingIdentifier.substring(trackingIdentifier.indexOf(":") + 1);
                                    originMetadata.setComment(trackingIdentifierType);
                                }
                            }
                            // as it was complicated to acquire the below code and as in the future
                            // we might access dedicated values from DICOM SR, I keep it as comment
                            // level measured values
                            // Attributes measurementGroupAttributes2 = measurementGroupSequence.get(2);
                            // if (measurementGroupAttributes2 != null) {
                            //     Sequence measuredValueSequence = measurementGroupAttributes2.getSequence(Tag.MeasuredValueSequence);
                            //     if (measuredValueSequence != null) {
                            //         Attributes measuredValueAttributes = measuredValueSequence.get(0);
                            //         if (measuredValueAttributes != null) {
                            //             // get numeric value and graphic data
                            //             String numericValue = measuredValueAttributes.getString(Tag.NumericValue);
                            //         }
                            //     }
                            //     Sequence graphicDataSequence = measurementGroupAttributes2.getSequence(Tag.ContentSequence);
                            //     if (graphicDataSequence != null) {
                            //         Attributes graphicDataAttributes = graphicDataSequence.get(0);
                            //         if (graphicDataAttributes != null) {
                            //             String graphicData = graphicDataAttributes.getString(Tag.GraphicData);
                            //         }
                            //     }
                            // }
                        }
                    }
                }
            }
        }
    }

}
