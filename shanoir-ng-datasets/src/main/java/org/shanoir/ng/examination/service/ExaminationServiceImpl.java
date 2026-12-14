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

package org.shanoir.ng.examination.service;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.solr.client.solrj.SolrServerException;
import org.hibernate.Hibernate;
import org.shanoir.ng.anonymization.uid.generation.UIDGeneration;
import org.shanoir.ng.dataset.security.DatasetSecurityService;
import org.shanoir.ng.dataset.model.Dataset;
import org.shanoir.ng.datasetacquisition.model.DatasetAcquisition;
import org.shanoir.ng.datasetacquisition.repository.DatasetAcquisitionRepository;
import org.shanoir.ng.datasetacquisition.service.DatasetAcquisitionService;
import org.shanoir.ng.dicom.web.StudyInstanceUIDAndSubjectNameHandler;
import org.shanoir.ng.dicom.web.service.DICOMWebService;
import org.shanoir.ng.examination.model.Examination;
import org.shanoir.ng.examination.repository.ExaminationRepository;
import org.shanoir.ng.processing.model.DatasetProcessing;
import org.shanoir.ng.shared.configuration.RabbitMQConfiguration;
import org.shanoir.ng.shared.error.FieldErrorMap;
import org.shanoir.ng.shared.event.ShanoirEvent;
import org.shanoir.ng.shared.event.ShanoirEventService;
import org.shanoir.ng.shared.exception.*;
import org.shanoir.ng.shared.model.Subject;
import org.shanoir.ng.shared.repository.SubjectRepository;
import org.shanoir.ng.shared.service.SecurityService;
import org.shanoir.ng.storage.StorageException;
import org.shanoir.ng.storage.StorageService;
import org.shanoir.ng.utils.KeycloakUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.util.Pair;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.multipart.MultipartFile;

import tools.jackson.databind.ObjectMapper;

/**
 * Examination service implementation.
 *
 * @author ifakhfakh
 *
 */
@Service
public class ExaminationServiceImpl implements ExaminationService {

    /**
     * Logger
     */
    private static final Logger LOG = LoggerFactory.getLogger(ExaminationServiceImpl.class);

    @Autowired
    private ExaminationRepository examinationRepository;

    @Autowired
    private SecurityService securityService;

    @Autowired
    private ShanoirEventService eventService;

    @Autowired
    private SubjectRepository subjectService;

    @Autowired
    private DatasetAcquisitionService datasetAcquisitionService;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StudyInstanceUIDAndSubjectNameHandler studyInstanceUIDHandler;

    @Autowired
    private DICOMWebService dicomWebService;

    @Autowired
    private StorageService storageService;

    @Autowired
    private DatasetAcquisitionRepository acquisitionRepository;

    @Autowired
    @Lazy
    private ExaminationService examinationService;

    @Autowired
    @Lazy
    private DatasetSecurityService datasetSecurityService;

    @Transactional
    public void deleteById(final Long id, ShanoirEvent event) throws ShanoirException, SolrServerException, IOException, RestServiceException {
        Optional<Examination> examinationOpt = examinationRepository.findById(id);
        if (examinationOpt.isEmpty()) {
            throw new EntityNotFoundException(Examination.class, id);
        }
        Examination examination = examinationOpt.get();

        List<Examination> childExam = examinationRepository.findBySourceId(id);
        if (!CollectionUtils.isEmpty(childExam)) {
            LOG.error("Can't delete examination with id " + id + " because it has been copied.");
            throw new RestServiceException(
                    new ErrorModel(
                            HttpStatus.UNPROCESSABLE_ENTITY.value(),
                            "This examination is linked to another examination, that was copied."
                    ));
        } else {
            List<DatasetAcquisition> dsAcqs = examination.getDatasetAcquisitions();
            if (dsAcqs != null) {
                Map<String, String> eventProperties = new HashMap<>();
                float progressMax = 0f;
                for (DatasetAcquisition dsAcq : dsAcqs) {
                    if (event != null) {
                        progressMax += dsAcq.getDatasets().size();
                        eventProperties.put("progressMax", String.valueOf(progressMax));
                        event.setEventProperties(eventProperties);
                    }
                }
                for (DatasetAcquisition dsAcq : dsAcqs) {
                    if (event != null) {
                        event.setMessage("Delete examination - acquisition with id : " + dsAcq.getId());
                        eventService.publishEvent(event);
                    }
                    this.datasetAcquisitionService.deleteByIdCascade(dsAcq.getId(), event);
                }
                if (event != null) {
                    event.setProgress(1f);
                    event.setMessage("Examination with id " + id + " successfully deleted.");
                    event.setStatus(ShanoirEvent.SUCCESS);
                    eventService.publishEvent(event);
                }
            }
            String studyInstanceUID = studyInstanceUIDHandler.findStudyInstanceUID(examination);
            if (examination.getSource() == null)
                dicomWebService.rejectExaminationFromPacs(studyInstanceUID);

            examinationRepository.deleteById(id);
        }
        rabbitTemplate.convertAndSend(RabbitMQConfiguration.RELOAD_BIDS, objectMapper.writeValueAsString(examination.getStudyId()));
    }

    @Async
    public void deleteExaminationAsync(Long examinationId, Long studyId, ShanoirEvent event) {
        try {
            storageService.deleteDirectoryExtraData(examinationId);
            examinationService.deleteById(examinationId, event);
            rabbitTemplate.convertAndSend(RabbitMQConfiguration.EXAMINATION_STUDY_DELETE_QUEUE, objectMapper.writeValueAsString(event));
            rabbitTemplate.convertAndSend(RabbitMQConfiguration.RELOAD_BIDS, objectMapper.writeValueAsString(studyId));
        } catch (Exception e) {
            event.setStatus(ShanoirEvent.ERROR);
            event.setMessage("Error during deletion of examination with id : " + examinationId);
            event.setReport(describeFailure(e));
            event.setProgress(-1f);
            eventService.publishEvent(event);
            LOG.error("Error during deletion of examination with id : " + examinationId);
            LOG.error("Exception e : ", e);
        }
    }

    /**
     * Why a deletion failed, for the report of its job: the message of the exception, then its cause
     * if there is one. The job only said that the deletion had failed, the reason was in the log.
     */
    private static String describeFailure(Exception e) {
        String report = e.getMessage() != null ? e.getMessage() : e.getClass().getName();
        Throwable cause = e.getCause();
        if (cause != null && cause != e) {
            report += " (caused by " + cause.getClass().getName() + ": " + cause.getMessage() + ")";
        }
        return report;
    }

    @Async
    public void deleteEmptyExamination(Long id) throws EntityNotFoundException {
        Optional<Examination> examinationOpt = examinationRepository.findById(id);
        if (examinationOpt.isEmpty()) {
            throw new EntityNotFoundException(Examination.class, id);
        }
        List<DatasetAcquisition> acquisitions = acquisitionRepository.findByExaminationIdWithDatasets(id);
        if (CollectionUtils.isEmpty(acquisitions)) {
            examinationRepository.deleteById(id);
        } else {
            LOG.warn("Trying to delete an examination with id {} that is not empty, deletion skipped.", id);
        }
    }

    public List<Examination> findAll() {
        if (KeycloakUtil.getTokenRoles().contains("ROLE_ADMIN")) {
            return examinationRepository.findAll();
        } else {
            List<Pair<Long, Long>> studyCenters = new ArrayList<>();
            Set<Long> unrestrictedStudies = new HashSet<Long>();
            securityService.getStudyCentersAndUnrestrictedStudies(studyCenters, unrestrictedStudies);
            return examinationRepository.findAllByStudyCenterOrStudyIdIn(studyCenters, unrestrictedStudies);
        }
    }

    public List<Examination> findAllWithAcqAndDatasets() {
        if (KeycloakUtil.getTokenRoles().contains("ROLE_ADMIN")) {
            return examinationRepository.findAllWithAcqAndDatasets();
        } else {
            List<Pair<Long, Long>> studyCenters = new ArrayList<>();
            Set<Long> unrestrictedStudies = new HashSet<Long>();
            securityService.getStudyCentersAndUnrestrictedStudies(studyCenters, unrestrictedStudies);
            return examinationRepository.findAllWithAcqAndDatasetsByStudyCenterOrStudyIdIn(studyCenters, unrestrictedStudies);
        }
    }

    @Transactional(readOnly = true)
    public Page<Examination> findPage(final Pageable pageable, boolean preclinical, String searchStr, String searchField) {
        List<Pair<Long, Long>> studyCenters = new ArrayList<>();
        Set<Long> unrestrictedStudies = new HashSet<Long>();
        securityService.getStudyCentersAndUnrestrictedStudies(studyCenters, unrestrictedStudies);
        if (searchStr != null && searchStr.length() >= 1) {
            Page<Examination> page = examinationRepository.findPageByStudyCenterOrStudyIdInAndSearch(studyCenters, unrestrictedStudies, pageable, preclinical, searchStr, searchField);
            page.forEach(examination -> Hibernate.initialize(examination.getCopies()));
            page.forEach(examination -> Hibernate.initialize(examination.getInstrumentBasedAssessmentList()));
            return page;
        } else {
            Page<Examination> page =  examinationRepository.findPageByStudyCenterOrStudyIdIn(studyCenters, unrestrictedStudies, pageable, preclinical);
            page.forEach(examination -> Hibernate.initialize(examination.getCopies()));
            page.forEach(examination -> Hibernate.initialize(examination.getInstrumentBasedAssessmentList()));
            return page;
        }
    }

    public Page<Examination> findPage(final Pageable pageable, String patientName) {
        if (patientName != null && patientName.length() > 64) {
            throw new IllegalArgumentException("A patient name cannot be longer than 64 chars, it exceed the data representation limit.");
        }
        if (KeycloakUtil.getTokenRoles().contains("ROLE_ADMIN")) {
            if (StringUtils.isNotEmpty(patientName)) {
                return examinationRepository.findAllBySubjectName(patientName, pageable);
            } else {
                return examinationRepository.findAll(pageable);
            }
        } else {
            List<Pair<Long, Long>> studyCenters = new ArrayList<>();
            Set<Long> unrestrictedStudies = new HashSet<Long>();
            securityService.getStudyCentersAndUnrestrictedStudies(studyCenters, unrestrictedStudies);
            if (StringUtils.isNotEmpty(patientName)) {
                return examinationRepository.findPageByStudyCenterOrStudyIdInAndSubjectName(studyCenters, unrestrictedStudies, patientName, pageable);
            } else {
                return examinationRepository.findPageByStudyCenterOrStudyIdIn(studyCenters, unrestrictedStudies, pageable);
            }
        }
    }

    public List<Examination> findBySubjectId(final Long subjectId) {
        return examinationRepository.findBySubjectId(subjectId);
    }

    public List<Long> findIdsByStudyId(Long studyId) {
        return examinationRepository.findIdsByStudyId(studyId);
    }

    public List<Examination> findByStudyId(Long studyId) {
        return examinationRepository.findByStudy_Id(studyId);
    }

    public Examination findById(final Long id) {
        return examinationRepository.findById(id).orElse(null);
    }

    public Examination save(final Examination examination) throws EntityNotFoundException {
        Examination savedExamination = null;
        Subject subToSet = this.subjectService.findById(examination.getSubject().getId()).orElse(null);
        if (subToSet == null) {
            throw new EntityNotFoundException(Subject.class, examination.getSubject().getId());
        }
        examination.setSubject(subToSet);
        savedExamination = examinationRepository.save(examination);
        return savedExamination;
    }

    @Transactional(rollbackFor = StorageException.class)
    public Examination saveWithExtraData(final Examination examination, final List<MultipartFile> files) throws EntityNotFoundException, StorageException {
        Examination savedExamination = save(examination);
        for (MultipartFile file : files) {
            if (addExtraData(savedExamination.getId(), file) == null) {
                // DB insert is rolled back, but files already stored are not: remove them (new examination => whole directory)
                try {
                    storageService.deleteDirectoryExtraData(savedExamination.getId());
                } catch (StorageException e) {
                    LOG.error("Could not clean extra data of rolled back examination {}", savedExamination.getId(), e);
                }
                throw new StorageException("Could not store extra data file " + file.getOriginalFilename()
                        + ", examination not created.", null);
            }
        }
        return savedExamination;
    }

    @Transactional(rollbackFor = { ShanoirException.class, StorageException.class })
    public Examination updateWithExtraData(final Examination examination, final List<MultipartFile> files) throws ShanoirException, StorageException {
        Long examinationId = examination.getId();
        // Only importers may add extra-data files: refuse before storing anything, the files would be orphaned
        if (!files.isEmpty() && !KeycloakUtil.isAdmin()
                && !datasetSecurityService.hasRightOnExamination(examinationId, "CAN_IMPORT")) {
            throw new AccessDeniedException("Adding extra data files requires the import right on the study.");
        }
        // A new file must not overwrite an existing one: it would be lost when cleaning up on failure
        for (MultipartFile file : files) {
            if (storageService.existsExtraData(examinationId, file.getOriginalFilename())) {
                throw new ShanoirException("A file named " + file.getOriginalFilename() + " already exists on this examination.",
                        HttpStatus.UNPROCESSABLE_ENTITY.value());
            }
        }
        // Store the files before the update, as the update deletes from the storage the files removed from the list
        List<String> storedFileNames = new ArrayList<>();
        try {
            for (MultipartFile file : files) {
                if (addExtraData(examinationId, file) == null) {
                    throw new StorageException("Could not store extra data file " + file.getOriginalFilename()
                            + ", examination not updated.", null);
                }
                storedFileNames.add(file.getOriginalFilename());
            }
            return update(examination);
        } catch (ShanoirException | StorageException | RuntimeException e) {
            // DB changes are rolled back, but files stored by this request are not: remove them
            for (String fileName : storedFileNames) {
                try {
                    storageService.deleteExtraData(examinationId, fileName);
                } catch (StorageException deleteException) {
                    LOG.error("Could not clean extra data file {} of examination {}", fileName, examinationId, deleteException);
                }
            }
            throw e;
        }
    }

    @Transactional
    public Examination update(final Examination examination) throws ShanoirException, StorageException {
        final Examination examinationDb = examinationRepository.findById(examination.getId()).orElse(null);
        if (examinationDb == null) {
            throw new EntityNotFoundException(Examination.class, examination.getId());
        }
        // The examination fields are edited by importers and by study administrators with the expert role,
        // the extra-data files by importers only: whatever the user is not allowed to change is dropped, not refused.
        boolean canImport = datasetSecurityService.hasRightOnExamination(examination.getId(), "CAN_IMPORT");
        if (!canImport) {
            examination.setExtraDataFilePathList(examinationDb.getExtraDataFilePathList());
        }
        boolean canEditFields = KeycloakUtil.isAdmin() || canImport || (KeycloakUtil.getTokenRoles().contains("ROLE_EXPERT")
                && datasetSecurityService.hasRightOnExamination(examination.getId(), "CAN_ADMINISTRATE"));
        if (!canEditFields) {
            updateExtraDataFilePathList(examinationDb, examination);
            examinationRepository.save(examinationDb);
            return examinationDb;
        }
        if (!KeycloakUtil.getTokenRoles().contains("ROLE_ADMIN") && !examinationDb.getCenterId().equals(examination.getCenterId())) {
            throw new AccessDeniedException("Cannot update the center of the examination, please ask an administrator.");
        }
        if (!KeycloakUtil.getTokenRoles().contains("ROLE_ADMIN") && !examinationDb.getStudyId().equals(examination.getStudyId())) {
            throw new AccessDeniedException("Cannot update the study of the examination, please ask an administrator.");
        }
        if (!KeycloakUtil.getTokenRoles().contains("ROLE_ADMIN")
                && !((examinationDb.getSubject() == null && examination.getSubject() == null) || examinationDb.getSubject().getId().equals(examination.getSubject().getId()))) {
            throw new AccessDeniedException("Cannot update the subject of the examination, please ask an administrator.");
        }
        updateExaminationValues(examinationDb, examination);
        examinationRepository.save(examinationDb);
        return examinationDb;
    }

    public List<Examination> findBySubjectIdStudyId(Long subjectId, Long studyId) {
        return examinationRepository.findBySubjectIdAndStudy_Id(subjectId, studyId);
    }

    public Long getExtraDataSizeByStudyId(Long studyId) throws StorageException {
        List<Examination> exams = this.findByStudyId(studyId);
        long size = 0L;
        for (Examination exam : exams) {
            for (String path : exam.getExtraDataFilePathList()) {
                size += storageService.getFileSizeExtraData(exam.getId(), path);
            }
        }
        return size;
    }

    public String addExtraData(final Long examinationId, final MultipartFile file) {
        try {
            LOG.info("Saving file {} for examination: {}", file.getOriginalFilename(), examinationId);
            return storageService.storeExtraData(
                    examinationId,
                    file.getOriginalFilename(),
                    file.getInputStream(),
                    file.getContentType(),
                    file.getSize());
        } catch (Exception e) {
            LOG.error("Error while uploading file {} for examination: {}. File not uploaded. {}",
                    file.getOriginalFilename(), examinationId, e);
            return null;
        }
    }

    public String addExtraDataFromFile(final Long examinationId, final File file) {
        try {
            LOG.info("Saving file {} for examination: {}", file.getName(), examinationId);
            try (InputStream inputStream = new FileInputStream(file)) {
                return storageService.storeExtraData(examinationId, file.getName(), inputStream,
                        Files.probeContentType(file.toPath()), // detect MIME type from file
                        file.length());
            }
        } catch (Exception e) {
            LOG.error("Error while uploading file {} for examination: {}. File not uploaded. {}",
                    file.getName(), examinationId, e);
            return null;
        }
    }

    @Transactional
    public void syncStudyInstanceUIDFromPacs(Long examinationId) throws ShanoirException {
        Examination examination = examinationRepository.findByIdWithAcquisitions(examinationId)
                .orElseThrow(() -> new EntityNotFoundException(Examination.class, examinationId));
        String studyInstanceUID = studyInstanceUIDHandler.findStudyInstanceUID(examination);
        if (studyInstanceUID == null) {
            throw new ShanoirException("Could not find StudyInstanceUID from WADO paths for examination: " + examinationId);
        }
        LOG.info("Syncing StudyInstanceUID {} from PACS for examination {}", studyInstanceUID, examinationId);
        examinationRepository.updateStudyInstanceUID(examinationId, studyInstanceUID);
    }

    public void generateStudyInstanceUID(Examination examination) {
        UIDGeneration generator = new UIDGeneration();
        String newUID = generator.getNewUID();
        examination.setStudyInstanceUID(newUID);
    }

    public void validate(BindingResult result) throws RestServiceException {
        final FieldErrorMap errors = new FieldErrorMap(result);
        if (!errors.isEmpty()) {
            ErrorModel error = new ErrorModel(HttpStatus.UNPROCESSABLE_ENTITY.value(), "Bad arguments", new ErrorDetails(errors));
            throw new RestServiceException(error);
        }
    }

    /**
     * Update some values of examination to save them in database.
     *
     * @param examinationDb examination found in database.
     * @param examination examination with new values.
     * @return database examination with new values.
     * @throws StorageException
     */
    private Examination updateExaminationValues(final Examination examinationDb, final Examination examination) throws StorageException {
        updateExtraDataFilePathList(examinationDb, examination);
        // If we updated the subject, we need to update datasets and processed datasets too
        if (!examination.getSubject().getId().equals(examinationDb.getSubject().getId())) {
            examinationDb.setSubject(examination.getSubject());
            for (DatasetAcquisition acquisition : examinationDb.getDatasetAcquisitions()) {
                for (Dataset ds : acquisition.getDatasets()) {
                    ds.setSubjectId(examination.getSubject().getId());
                    // Processed datasets
                    for (DatasetProcessing processing : ds.getProcessings()) {
                        for (Dataset procDs : processing.getOutputDatasets()) {
                            procDs.setSubjectId(examination.getSubject().getId());
                        }
                    }
                }
            }
        }

        examinationDb.setCenterId(examination.getCenterId());
        examinationDb.setComment(examination.getComment());
        examinationDb.setExaminationDate(examination.getExaminationDate());
        examinationDb.setNote(examination.getNote());
        examinationDb.setStudy(examination.getStudy());
        examinationDb.setDataReuseAgreement(examination.getDataReuseAgreement());
        examinationDb.setSubjectWeight(examination.getSubjectWeight());
        examinationDb.setWeightUnitOfMeasure(examination.getWeightUnitOfMeasure());
        examinationDb.setInstrumentBasedAssessmentList(examination.getInstrumentBasedAssessmentList());
        return examinationDb;
    }

    /**
     * Update the extra-data paths of the examination: delete the files not present anymore.
     *
     * @param examinationDb examination found in database.
     * @param examination examination with the new extra-data paths.
     * @throws StorageException
     */
    private void updateExtraDataFilePathList(final Examination examinationDb, final Examination examination) throws StorageException {
        if (examinationDb.getExtraDataFilePathList() != null) {
            for (String filePath : examinationDb.getExtraDataFilePathList()) {
                if (!examination.getExtraDataFilePathList().contains(filePath)) {
                    storageService.deleteExtraData(examination.getId(), filePath);
                }
            }
        }
        examinationDb.setExtraDataFilePathList(examination.getExtraDataFilePathList() != null
                ? examination.getExtraDataFilePathList().stream().distinct().collect(Collectors.toList())
                : null);
    }
}
