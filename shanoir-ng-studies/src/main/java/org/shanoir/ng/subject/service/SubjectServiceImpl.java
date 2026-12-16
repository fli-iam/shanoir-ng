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

package org.shanoir.ng.subject.service;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.hibernate.Hibernate;
import org.shanoir.ng.shared.configuration.RabbitMQConfiguration;
import org.shanoir.ng.shared.core.model.AbstractEntity;
import org.shanoir.ng.shared.core.model.IdName;
import org.shanoir.ng.shared.event.ShanoirEvent;
import org.shanoir.ng.shared.event.ShanoirEventService;
import org.shanoir.ng.shared.event.ShanoirEventType;
import org.shanoir.ng.shared.exception.EntityNotFoundException;
import org.shanoir.ng.shared.exception.MicroServiceCommunicationException;
import org.shanoir.ng.shared.exception.ShanoirException;
import org.shanoir.ng.shared.security.rights.StudyUserRight;
import org.shanoir.ng.study.model.Study;
import org.shanoir.ng.study.repository.StudyRepository;
import org.shanoir.ng.study.repository.StudyUserRepository;
import org.shanoir.ng.study.security.StudySecurityService;
import org.shanoir.ng.studycenter.StudyCenter;
import org.shanoir.ng.studyexamination.StudyExaminationRepository;
import org.shanoir.ng.subject.dto.SimpleSubjectDTO;
import org.shanoir.ng.subject.dto.SubjectBatchDTO;
import org.shanoir.ng.subject.dto.SubjectDTO;
import org.shanoir.ng.subject.dto.mapper.SubjectMapper;
import org.shanoir.ng.subject.model.Subject;
import org.shanoir.ng.subject.repository.SubjectRepository;
import org.shanoir.ng.tag.model.Tag;
import org.shanoir.ng.tag.repository.TagRepository;
import org.shanoir.ng.utils.KeycloakUtil;
import org.shanoir.ng.utils.Utils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Subject service implementation.
 *
 * @author msimon
 *
 */
@Service
public class SubjectServiceImpl implements SubjectService {

    private static final String FORMAT_CENTER_CODE = "000";

    private static final String FORMAT_SUBJECT_CODE = "0000";

    @Autowired
    private SubjectRepository subjectRepository;

    @Autowired
    private TagRepository tagRepository;

    @Autowired
    private StudyRepository studyRepository;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private StudyUserRepository studyUserRepository;

    @Autowired
    private StudySecurityService studySecurityService;

    @Autowired
    private SubjectMapper subjectMapper;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StudyExaminationRepository studyExaminationRepository;

    @Autowired
    private ShanoirEventService eventService;

    private static final Logger LOG = LoggerFactory.getLogger(SubjectServiceImpl.class);

    @Override
    @Transactional
    public void deleteById(final Long id) throws ShanoirException {
        Optional<Subject> subjectOpt = subjectRepository.findById(id);
        if (subjectOpt.isEmpty()) {
            throw new EntityNotFoundException(Subject.class, id);
        }
        // The datasets ms refuses to delete copied examinations: check it before deleting
        // the subject here, otherwise its copied data would be left without subject.
        if (hasCopiedData(id)) {
            throw new ShanoirException("This subject has data that was copied into another study."
                    + " Delete the copies first.", HttpStatus.UNPROCESSABLE_ENTITY.value());
        }

        Subject subject = subjectOpt.get();
        ShanoirEvent event = publishSubjectEvent(subject, ShanoirEventType.DELETE_SUBJECT_EVENT);

        // Delete all associated study_examination
        studyExaminationRepository.deleteBySubjectId(id);
        subject.getTags().clear();
        subjectRepository.deleteById(id);
        if (subject.isPreclinical())
            rabbitTemplate.convertAndSend(RabbitMQConfiguration.DELETE_ANIMAL_SUBJECT_QUEUE, id.toString());

        // The event is sent instead of the sole subject id, so that ms datasets knows which user
        // asked for the deletion and can historize the deletions it cascades in the study.
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfiguration.DELETE_SUBJECT_QUEUE,
                    objectMapper.writeValueAsString(event));
        } catch (JacksonException e) {
            LOG.error("Could not request the deletion of the data of subject {}", id, e);
            throw new IllegalStateException(
                    "Error while communicating with MS Datasets to delete subject " + id, e);
        }
    }

    @Override
    public List<Subject> findAll() {
        // copyList is to prevent a bug with @postFilter
        return Utils.copyList(Utils.toList(subjectRepository.findAll()));
    }

    @Override
    public Iterable<Subject> findAllById(List<Long> subjectIds) {
        return subjectRepository.findAllById(subjectIds);
    }

    @Override
    public Subject findByStudyIdAndName(Long id, String name) {
        return subjectRepository.findByStudyIdAndName(id, name);
    }

    @Override
    public List<IdName> findAllNames() {
        Iterable<Subject> subjects;
        if (KeycloakUtil.getTokenRoles().contains("ROLE_ADMIN")) {
            subjects = subjectRepository.findAll();
        } else {
            Long userId = KeycloakUtil.getTokenUserId();
            List<Long> studyIds = studyUserRepository.findDistinctStudyIdByUserId(userId,
                    StudyUserRight.CAN_SEE_ALL.getId());
            subjects = subjectRepository.findByStudyIdIn(studyIds);
        }
        return getIdNamesFromSubjects(subjects);
    }

    @Override
    public List<IdName> findNames(List<Long> subjectIds) {
        Iterable<Subject> subjects;
        if (KeycloakUtil.getTokenRoles().contains("ROLE_ADMIN")) {
            subjects = subjectRepository.findAllById(subjectIds);
        } else {
            Long userId = KeycloakUtil.getTokenUserId();
            List<Long> studyIds = studyUserRepository.findDistinctStudyIdByUserId(userId,
                    StudyUserRight.CAN_SEE_ALL.getId());
            subjects = subjectRepository.findByStudyIdInAndIdIn(studyIds, subjectIds);
        }
        return getIdNamesFromSubjects(subjects);
    }

    private List<IdName> getIdNamesFromSubjects(Iterable<Subject> subjects) {
        if (subjects == null) {
            return new ArrayList<>();
        }
        List<IdName> names = new ArrayList<>();
        for (Subject subject : subjects) {
            IdName name = new IdName(subject.getId(), subject.getName());
            names.add(name);
        }
        return names;
    }

    @Override
    @Transactional
    public Subject findById(final Long id) {
        Subject subject = subjectRepository.findById(id).orElse(null);
        if (subject != null) {
            Hibernate.initialize(subject.getTags());
        }
        return subject;
    }

    @Override
    @Transactional
    public Subject create(Subject subject, boolean withAMQP) throws ShanoirException {
        return create(subject, withAMQP, true);
    }

    @Override
    @Transactional
    public Subject create(Subject subject, boolean withAMQP, boolean checkNamePattern) throws ShanoirException {
        subject = prepareSubjectForCreation(subject);
        if (checkNamePattern) {
            checkSubjectNamePattern(subject);
        }
        Subject subjectDb;
        try {
            subjectDb = subjectRepository.save(subject);
        } catch (DataIntegrityViolationException e) {
            throw new ShanoirException("Subject with the same name already exists in the study.", HttpStatus.CONFLICT.value());
        }

        LOG.info("New subject created with ID: {} and Name: {}", subjectDb.getId(), subjectDb.getName());
        if (withAMQP) {
            try {
                updateSubjectInMicroservices(subjectMapper.subjectToSubjectDTO(subjectDb));
            } catch (MicroServiceCommunicationException e) {
                LOG.error("Unable to propagate subject creation to microservices: ", e);
            }
        }

        publishSubjectEvent(subjectDb, ShanoirEventType.CREATE_SUBJECT_EVENT);
        return subjectDb;
    }

    @Override
    @Transactional
    public Subject createAutoIncrement(Subject subject, final Long centerId, boolean withAMQP) throws ShanoirException {
        subject = prepareSubjectForCreation(subject);
        DecimalFormat formatterCenter = new DecimalFormat(FORMAT_CENTER_CODE);
        String subjectNameCenterPrefix = formatterCenter.format(centerId);
        int maxSubjectNameNumber = 0;
        Subject subjectMaxFoundByCenter = findSubjectFromCenterCode(subjectNameCenterPrefix);
        if (subjectMaxFoundByCenter != null) { // subjects for centerId exist already
            String maxNameToIncrement = subjectMaxFoundByCenter.getName().substring(subjectNameCenterPrefix.length());
            maxSubjectNameNumber = Integer.parseInt(maxNameToIncrement);
        }
        maxSubjectNameNumber += 1;
        DecimalFormat formatterSubject = new DecimalFormat(FORMAT_SUBJECT_CODE);
        String subjectName = subjectNameCenterPrefix + formatterSubject.format(maxSubjectNameNumber);
        subject.setName(subjectName);
        Subject subjectDb = subjectRepository.save(subject);
        if (withAMQP) {
            try {
                updateSubjectInMicroservices(subjectMapper.subjectToSubjectDTO(subjectDb));
            } catch (MicroServiceCommunicationException e) {
                LOG.error("Unable to propagate subject creation to dataset microservice: ", e);
            }
        }

        publishSubjectEvent(subjectDb, ShanoirEventType.CREATE_SUBJECT_EVENT);
        return subjectDb;
    }

    /**
     * Forbid subject creation in draft studies and replace detached tags
     * with their managed counterparts.
     *
     * @param subject
     * @return
     * @throws ShanoirException
     */
    private Subject prepareSubjectForCreation(Subject subject) throws ShanoirException {
        if (subject.getStudy() != null && subject.getStudy().getId() != null) {
            Long studyId = subject.getStudy().getId();
            Optional<Boolean> isDraft = studyRepository.findIsDraftById(studyId);
            if (isDraft.orElse(false)) {
                throw new ShanoirException(
                    "Cannot create subjects in draft studies. Study must be approved first.",
                    HttpStatus.FORBIDDEN.value());
            }
        }

        if (subject.getTags() != null && !subject.getTags().isEmpty()) {
            Set<Tag> managedTags = new HashSet<>();
            List<Long> tagIds = subject.getTags().stream()
                    .map(Tag::getId)
                    .collect(Collectors.toList());
            Iterable<Tag> managedTagsIt = tagRepository.findAllById(tagIds);
            managedTagsIt.forEach(managedTags::add);
            subject.setTags(managedTags);
        }
        return subject;
    }

    /**
     * Checks the subject's commonName (name) against the study's subjectNamePattern, if one is
     * configured. Only applies to names chosen by a user: the Shanoir web interface, the copy of
     * datasets to another study and ShanoirUploader in manual subject name mode. It is skipped
     * for preclinical subjects, for names generated by the server (createAutoIncrement) and for
     * creations with checkNamePattern false (BIDS, multi-DICOM and ShanoirUploader folder imports).
     */
    private void checkSubjectNamePattern(Subject subject) throws ShanoirException {
        if (subject.isPreclinical() || subject.getStudy() == null || subject.getStudy().getId() == null) {
            return;
        }
        Study study = studyRepository.findById(subject.getStudy().getId()).orElse(null);
        String pattern = SubjectNamePatterns.toRegex(study);
        if (pattern == null) {
            return;
        }
        String name = subject.getName();
        if (name == null || !name.matches(pattern)) {
            String unknownCenterIndex = SubjectNamePatterns.unknownCenterIndex(study, name);
            throw new ShanoirException(unknownCenterIndex != null
                    ? "Subject name \"" + name + "\": the center index \"" + unknownCenterIndex + "\" does not exist in this study."
                        + " Existing center indexes: " + String.join(", ", SubjectNamePatterns.centerPrefixes(study)) + "."
                    : "Subject name \"" + name + "\" does not match the pattern required by this study.",
                HttpStatus.UNPROCESSABLE_ENTITY.value());
        }
        if (SubjectNamePatterns.usesCenterIndex(study)) {
            // a user restricted to some centers of the study can only use the indexes of these centers
            List<String> allowedIndexes = allowedCenterIndexes(study);
            if (!name.matches(SubjectNamePatterns.toRegex(study, allowedIndexes))) {
                throw new ShanoirException(allowedIndexes.isEmpty()
                        ? "Subject name \"" + name + "\": none of the centers you have rights on in this study has an index"
                            + " for the subject names. Please ask an administrator of the study to set it."
                        : "Subject name \"" + name + "\" must contain the index of a center you have rights on in this study: "
                            + String.join(", ", allowedIndexes) + ".",
                    HttpStatus.UNPROCESSABLE_ENTITY.value());
            }
        }
    }

    @Override
    public List<String> allowedCenterIndexes(Study study) {
        if (!SubjectNamePatterns.usesCenterIndex(study)) {
            return List.of();
        }
        List<StudyCenter> studyCenters = study.getStudyCenterList() == null ? List.of() : study.getStudyCenterList();
        return SubjectNamePatterns.centerPrefixes(studySecurityService.filterAccessibleCenters(study.getId(), studyCenters,
                studyCenter -> studyCenter.getCenter() == null ? null : studyCenter.getCenter().getId()));
    }

    @Override
    @Transactional
    public Subject update(final Subject subjectNew) throws ShanoirException {
        Subject subjectOld = subjectRepository.findById(subjectNew.getId()).orElse(null);
        if (subjectOld == null) {
            throw new EntityNotFoundException(Subject.class, subjectNew.getId());
        }
        Hibernate.initialize(subjectOld.getTags());
        if (!subjectOld.getName().equals(subjectNew.getName())) {
            throw new ShanoirException("You can not update the subject name.", HttpStatus.FORBIDDEN.value());
        }
        // The study of a subject can not be changed: its examinations keep the study id they
        // have been created with, and its tags belong to the tag list of that study. A study
        // sent as null, absent or without an id leaves the subject in its study.
        Long newStudyId = subjectNew.getStudy() != null ? subjectNew.getStudy().getId() : null;
        Long oldStudyId = subjectOld.getStudy() != null ? subjectOld.getStudy().getId() : null;
        if (newStudyId != null && !newStudyId.equals(oldStudyId)) {
            throw new ShanoirException("You can not update the subject study.", HttpStatus.FORBIDDEN.value());
        }
        subjectOld = updateSubjectValues(subjectOld, subjectNew);
        subjectOld = subjectRepository.save(subjectOld);
        updateSubjectInMicroservices(subjectMapper.subjectToSubjectDTO(subjectOld));
        publishSubjectEvent(subjectOld, ShanoirEventType.UPDATE_SUBJECT_EVENT);
        return subjectOld;
    }

    private Subject updateSubjectValues(final Subject subjectOld, final Subject subjectNew) throws ShanoirException {
        // We can not update subject name, study, birth date, identifier and pseudonymus hash values
        subjectOld.setSex(subjectNew.getSex());
        subjectOld.setManualHemisphericDominance(subjectNew.getManualHemisphericDominance());
        subjectOld.setLanguageHemisphericDominance(subjectNew.getLanguageHemisphericDominance());
        subjectOld.setImagedObjectCategory(subjectNew.getImagedObjectCategory());
        subjectOld.setUserPersonalCommentList(subjectNew.getUserPersonalCommentList());
        subjectOld.setStudyIdentifier(subjectNew.getStudyIdentifier());
        subjectOld.setSubjectType(subjectNew.getSubjectType());
        if (subjectNew.getTags() != null) {
            subjectOld.setTags(subjectNew.getTags());
            // The tags are cascaded, so they are saved with the study of the subject: the
            // client sends them without one.
            for (Tag tagOld : subjectOld.getTags()) {
                tagOld.setStudy(subjectOld.getStudy());
            }
        }

        subjectOld.setPhysicallyInvolved(subjectNew.isPhysicallyInvolved());
        subjectOld.setQualityTag(subjectNew.getQualityTag());
        return subjectOld;
    }

    @Override
    public boolean updateSubjectInMicroservices(SubjectDTO subjectDTO) throws MicroServiceCommunicationException {
        try {
            rabbitTemplate.convertSendAndReceive(RabbitMQConfiguration.SUBJECT_UPDATE_QUEUE,
                    objectMapper.writeValueAsString(subjectDTO));
            return true;
        } catch (AmqpException | JacksonException e) {
            throw new MicroServiceCommunicationException(
                    "Error while communicating with MS Datasets to update subject.");
        }
    }

    @Override
    public boolean updateSubjectBatchInMicroservices(List<Subject> subjects) throws MicroServiceCommunicationException {
        try {
            List<SubjectDTO> subjectDTOs = subjects.stream()
                    .map(subject -> subjectMapper.subjectToSubjectDTO(subject))
                    .collect(Collectors.toList());
            SubjectBatchDTO batchDTO = new SubjectBatchDTO();
            batchDTO.setSubjects(subjectDTOs);
            rabbitTemplate.convertSendAndReceive(
                    RabbitMQConfiguration.SUBJECT_BATCH_UPDATE_QUEUE,
                    objectMapper.writeValueAsString(batchDTO));
            return true;
        } catch (AmqpException | JacksonException e) {
            throw new MicroServiceCommunicationException("Error while communicating with MS Datasets to batch update subjects.");
        }
    }

    /**
     * If preclinical is null, doesn't use it. Else it filters the subjects
     * depending of the given value true/false.
     */
    @Override
    public List<SimpleSubjectDTO> findAllSubjectsOfStudyAndPreclinical(final Long studyId, final Boolean preclinical) {
        List<SimpleSubjectDTO> simpleSubjectDTOList = new ArrayList<>();
        List<Subject> subjects;
        if (KeycloakUtil.getTokenRoles().contains("ROLE_ADMIN")) {
            subjects = subjectRepository.findByStudy_Id(studyId);
        } else {
            Long userId = KeycloakUtil.getTokenUserId();
            subjects = subjectRepository.findByStudyIdAndStudy_StudyUserList_UserId(studyId, userId);
        }
        for (Subject sub : subjects) {
            if (preclinical == null || preclinical.equals(sub.isPreclinical())) {
                SimpleSubjectDTO simpleSubjectDTO = new SimpleSubjectDTO();
                simpleSubjectDTO.setId(sub.getId());
                simpleSubjectDTO.setName(sub.getName());
                simpleSubjectDTO.setIdentifier(sub.getIdentifier());
                simpleSubjectDTO.setImagedObjectCategory(sub.getImagedObjectCategory());
                simpleSubjectDTO.setLanguageHemisphericDominance(sub.getLanguageHemisphericDominance());
                simpleSubjectDTO.setManualHemisphericDominance(sub.getManualHemisphericDominance());
                simpleSubjectDTO.setStudyId(studyId);
                simpleSubjectDTO.setStudyIdentifier(sub.getStudyIdentifier());
                simpleSubjectDTO.setSubjectType(sub.getSubjectType());
                simpleSubjectDTO.setPhysicallyInvolved(sub.isPhysicallyInvolved());
                simpleSubjectDTOList.add(simpleSubjectDTO);
            }
        }
        return simpleSubjectDTOList;
    }

    @Override
    public List<SimpleSubjectDTO> findAllSubjectsOfStudyId(final Long studyId) {
        return findAllSubjectsOfStudyAndPreclinical(studyId, null);
    }

    @Override
    public Subject findByIdentifierInStudiesWithRights(String identifier, List<Study> studies) {
        Iterable<Long> studyIds = studies.stream().map(AbstractEntity::getId).collect(Collectors.toList());
        return subjectRepository.findFirstByIdentifierAndStudyIdIn(identifier, studyIds);
    }

    @Override
    public Subject findSubjectFromCenterCode(final String centerCode) {
        if (centerCode == null || "".equals(centerCode)) {
            return null;
        }
        return subjectRepository.findSubjectFromCenterCode(centerCode + "%");
    }

    @Override
    public Page<Subject> getClinicalFilteredPageByStudies(Pageable page, String name, List<Study> studies) {
        Iterable<Long> studyIds = studies.stream().map(AbstractEntity::getId).collect(Collectors.toList());
        return subjectRepository.findDistinctByPreclinicalIsFalseAndNameContainingAndStudyIdIn(name,
                page, studyIds);
    }

    @Transactional(readOnly = true)
    public List<Subject> findByPreclinical(boolean preclinical) {
        List<Subject> list = subjectRepository.findByPreclinical(preclinical);
        list.stream().map(Subject::getStudy).distinct().toList().forEach(study -> Hibernate.initialize(study.getTags()));
        return list;
    }

    @Override
    public boolean existsSubjectWithNameInStudy(String name, Long studyId) {
        return this.subjectRepository.findByStudyIdAndName(studyId, name) != null;
    }

    @Override
    public boolean isSubjectNameExistForStudy(Long studyId, String subjectName) {
        return this.subjectRepository.existsByStudyIdAndName(studyId, subjectName);
    }

    /**
     * Use this method to publish historic event related to subjects in a study.
     *
     * The deletion event is published as a running task: the examinations, acquisitions and
     * datasets of the subject are deleted asynchronously by ms datasets, that completes it.
     *
     * @param subject the involved subject
     * @param eventType the type of event
     * @return the published event
     */
    /**
     * Ask the datasets ms if some examinations of this subject were copied into another study.
     * When the datasets ms does not answer, the deletion is refused rather than risking orphan data.
     */
    private boolean hasCopiedData(Long subjectId) throws ShanoirException {
        Object reply;
        try {
            reply = rabbitTemplate.convertSendAndReceive(RabbitMQConfiguration.SUBJECT_HAS_COPIED_DATA_QUEUE, subjectId);
        } catch (AmqpException e) {
            LOG.error("Could not check whether subject {} has copied data", subjectId, e);
            reply = null;
        }
        if (reply == null) {
            throw new ShanoirException("Could not check whether this subject has copied data, it was not deleted.",
                    HttpStatus.SERVICE_UNAVAILABLE.value());
        }
        return Boolean.TRUE.equals(reply);
    }

    private ShanoirEvent publishSubjectEvent(Subject subject, String eventType) {
        Study study = subject.getStudy();
        String eventMsg;

        switch (eventType) {
            case ShanoirEventType.CREATE_SUBJECT_EVENT:
                eventMsg = "Subject " + subject.getName() + " (id: " + subject.getId() + ") created";
                break;
            case ShanoirEventType.DELETE_SUBJECT_EVENT:
                eventMsg = "Deleting subject " + subject.getName() + " (id: " + subject.getId() + ")...";
                break;
            case ShanoirEventType.UPDATE_SUBJECT_EVENT:
                eventMsg = "Subject " + subject.getName() + " (id: " + subject.getId() + ") updated";
                break;
            default:
                eventMsg = "Unknown subject event type: "  + eventType;
        }
        ShanoirEvent event;
        if (ShanoirEventType.DELETE_SUBJECT_EVENT.equals(eventType)) {
            event = new ShanoirEvent(
                    eventType,
                    subject.getId().toString(),
                    KeycloakUtil.getTokenUserId(),
                    eventMsg,
                    ShanoirEvent.IN_PROGRESS,
                    0f,
                    study.getId());
        } else {
            event = new ShanoirEvent(
                    eventType,
                    subject.getId().toString(),
                    KeycloakUtil.getTokenUserId(),
                    eventMsg,
                    ShanoirEvent.SUCCESS,
                    study.getId());
        }
        eventService.publishEvent(event);
        return event;
    }
}
