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

package org.shanoir.ng.study.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.shanoir.ng.center.model.Center;
import org.shanoir.ng.center.repository.CenterRepository;
import org.shanoir.ng.shared.configuration.RabbitMQConfiguration;
import org.shanoir.ng.shared.core.model.IdName;
import org.shanoir.ng.shared.dataset.RelatedDataset;
import org.shanoir.ng.shared.event.ShanoirEvent;
import org.shanoir.ng.shared.event.ShanoirEventService;
import org.shanoir.ng.shared.event.ShanoirEventType;
import org.shanoir.ng.shared.exception.MicroServiceCommunicationException;
import org.shanoir.ng.shared.exception.ShanoirException;
import org.shanoir.ng.study.dto.CopyData;
import org.shanoir.ng.study.model.Study;
import org.shanoir.ng.studycenter.StudyCenter;
import org.shanoir.ng.subject.model.Subject;
import org.shanoir.ng.subject.repository.SubjectRepository;
import org.shanoir.ng.subject.service.SubjectNamePatterns;
import org.shanoir.ng.subject.service.SubjectService;
import org.shanoir.ng.tag.model.Tag;
import org.shanoir.ng.utils.KeycloakUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Implementation of RelatedDataset service.
 *
 */
@Component
public class RelatedDatasetServiceImpl implements RelatedDatasetService {

    @Autowired
    private StudyService studyService;

    @Autowired
    private CenterRepository centerRepository;

    @Autowired
    private SubjectService subjectService;

    @Autowired
    private SubjectRepository subjectRepository;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ShanoirEventService eventService;

    @PersistenceContext
    private EntityManager entityManager;

    private static final Logger LOG = LoggerFactory.getLogger(RelatedDatasetServiceImpl.class);

    private static final int SUBJECT_BATCH_SIZE = 200;


    @Override
    @Transactional
    public Long copyData(CopyData copyData) throws ShanoirException {
        ShanoirEvent event = new ShanoirEvent(
                ShanoirEventType.COPY_DATASET_EVENT,
                String.valueOf(copyData.getTargetStudyId()),
                KeycloakUtil.getTokenUserId(),
                "Copy datasets, starting...",
                ShanoirEvent.IN_PROGRESS
        );
        if (copyData.getTaskId() != null) {
            // if taskId is provided, it means that the copy process has already been started and we are in
            // the context of a batch copy
            event.setId(copyData.getTaskId());
        }
        eventService.publishEvent(event);
        try {
            Study targetStudy = studyService.findById(copyData.getTargetStudyId());
            // centers first: the subject name pattern of the target study depends on its centers
            addCentersInTargetStudy(copyData.getCenterIds(), targetStudy, event);
            Map<Long, IdName> subjectMapping = createSubjectsInTargetStudy(copyData.getSubjects(), copyData.getCenterIds(), targetStudy, event);
            copyDatasetsToStudy(copyData.getDatasetIds(), copyData.getTargetStudyId(), subjectMapping, event);
        } catch (ShanoirException | RuntimeException e) {
            // the event is already published as in progress: close it, as the transaction is rolled back
            eventService.publishErrorEvent(event, "Copy datasets failed: " + e.getMessage());
            throw e;
        }
        return event.getId();
    }

    private Map<Long, IdName> createSubjectsInTargetStudy(List<CopyData.SubjectCopy> subjects, List<Long> copiedCenterIds,
            Study targetStudy, ShanoirEvent event) throws ShanoirException {
        LOG.info("Starting createSubjectsInTargetStudy");
        eventService.publishEvent(event, "Creating subjects in target study", 0f);
        long startTime = System.currentTimeMillis();

        Map<Long, IdName> subjectMapping = new HashMap<>();
        List<Subject> createdSubjects = new ArrayList<>();
        int i = 0;
        Map<Long, Subject> sourceSubjects = subjectRepository.findWithTagsByIdIn(subjects.stream().map(CopyData.SubjectCopy::getId).toList()).stream()
                .collect(Collectors.toMap(Subject::getId, s -> s));
        checkInputSubjects(subjects, sourceSubjects);
        Map<String, Tag> targetTagsByName = createTagsInTargetStudy(sourceSubjects.values(), targetStudy);

        List<String> names = subjects.stream()
                .map(CopyData.SubjectCopy::getNewName)
                .toList();
        Map<String, IdName> existingByName = subjectRepository.findByStudyIdAndNameIn(targetStudy.getId(), names).stream()
                .collect(Collectors.toMap(Subject::getName, s -> new IdName(s.getId(), s.getName())));

        String namePattern = SubjectNamePatterns.toRegex(targetStudy);
        Map<String, Long> lastIdByNameBase = new HashMap<>();

        for (CopyData.SubjectCopy subjectCopy : subjects) {
            Subject sourceSubject = sourceSubjects.get(subjectCopy.getId()); // cannot be null because of checkInputSubjects
            String newName = subjectCopy.getNewName();
            boolean generatedName = false;
            if (namePattern != null && (newName == null || newName.trim().isEmpty())) {
                // without a name, the source subject's name would be kept, which can't satisfy the target pattern
                Long centerId = subjectCopy.getCenterId() != null ? subjectCopy.getCenterId()
                        : (copiedCenterIds != null && copiedCenterIds.size() == 1 ? copiedCenterIds.get(0) : null);
                newName = generateSubjectName(targetStudy, centerId, lastIdByNameBase);
                generatedName = true;
            }
            Subject targetSubject = generatedName ? null : existingByName.get(newName);
            if (targetSubject == null) {
                Subject createdSubject = createNewSubjectInTargetStudy(targetStudy, sourceSubject, newName, targetTagsByName, false);
                IdName createdIdName = new IdName(createdSubject.getId(), createdSubject.getName());
                existingByName.put(createdIdName.getName(), createdIdName);
                subjectMapping.put(sourceSubject.getId(), createdIdName);
                createdSubjects.add(createdSubject);
                if (++i % SUBJECT_BATCH_SIZE == 0) {
                    // sent before clear() so that the DTO mapping runs on managed entities
                    subjectService.updateSubjectBatchInMicroservices(createdSubjects);
                    createdSubjects.clear();
                    entityManager.flush();
                    entityManager.clear();
                }
            } else {
                // subject with same name already exists in target study, whether it was created in this batch or already existed,
                // we consider that it's the same subject and we map source subject to existing one in target study
                subjectMapping.put(sourceSubject.getId(), targetSubject);
            }
        }
        if (!createdSubjects.isEmpty()) {
            subjectService.updateSubjectBatchInMicroservices(createdSubjects);
        }
        long stopTime = System.currentTimeMillis();
        long elapsedTime = stopTime - startTime;
        LOG.info("Finished createSubjectsInTargetStudy: " + elapsedTime + "ms");
        return subjectMapping;
    }

    private void checkInputSubjects(List<CopyData.SubjectCopy> inputSubjects, Map<Long, Subject> sourceSubjects) throws IllegalArgumentException {
        for (CopyData.SubjectCopy subjectCopy : inputSubjects) {
            if (subjectCopy == null) {
                throw new IllegalArgumentException("Subject copy entry is null.");
            }
            if (subjectCopy.getId() == null) {
                throw new IllegalArgumentException("Subject copy entry has null ID.");
            }
            if (!sourceSubjects.containsKey(subjectCopy.getId())) {
                throw new IllegalArgumentException(
                    "Copy dataset(s): source subject with ID " + subjectCopy.getId() + " not found.");
            }
        }
    }

    /**
     * Next free name matching the target study's pattern: first custom name prefix (or study name),
     * the center index when the pattern uses it, then the next unused identifier. The center index is
     * the one of the copied datasets' center in the target study or, when this center has none (e.g. an
     * imaging center only used for acquisitions), the one of the only indexed center the user has rights on.
     *
     * @param lastIdByNameBase last identifier given per name base during this copy, so subjects of the
     *                         same batch don't get the same name
     */
    private String generateSubjectName(Study targetStudy, Long centerId,
            Map<String, Long> lastIdByNameBase) throws ShanoirException {
        String centerPrefix = null;
        if (SubjectNamePatterns.usesCenterIndex(targetStudy)) {
            if (centerId != null && targetStudy.getStudyCenterList() != null) {
                centerPrefix = targetStudy.getStudyCenterList().stream()
                        .filter(studyCenter -> studyCenter.getCenter() != null && centerId.equals(studyCenter.getCenter().getId()))
                        .map(StudyCenter::getSubjectNamePrefix)
                        .filter(prefix -> prefix != null && !prefix.isEmpty())
                        .findFirst().orElse(null);
            }
            List<String> allowedIndexes = subjectService.allowedCenterIndexes(targetStudy);
            if (centerPrefix == null || !allowedIndexes.contains(centerPrefix)) {
                centerPrefix = allowedIndexes.size() == 1 ? allowedIndexes.get(0) : null;
            }
        }
        SubjectNamePatterns.NameBase nameBase = SubjectNamePatterns.nameBase(targetStudy, centerPrefix);
        if (nameBase == null) {
            // the pattern requires a center index, and the one to use can't be chosen
            throw new ShanoirException("The subject names of study \"" + targetStudy.getName() + "\" contain a center index,"
                    + " which can't be chosen automatically for the copied subject: please enter the subject name.",
                    HttpStatus.UNPROCESSABLE_ENTITY.value());
        }
        String base = nameBase.base();
        Long lastId = lastIdByNameBase.get(base);
        if (lastId == null) {
            lastId = 0L;
            for (String name : subjectRepository.findNamesByStudyIdAndNameStartingWith(targetStudy.getId(), base)) {
                // LIKE treats "_" and "%" as wildcards, so re-check the exact prefix
                String id = name.startsWith(base) ? name.substring(base.length()) : "";
                if (id.length() == nameBase.idLength() && id.chars().allMatch(Character::isDigit)) {
                    try {
                        lastId = Math.max(lastId, Long.parseLong(id));
                    } catch (NumberFormatException e) {
                        // identifier too long for a long: not one we could have generated, ignore it
                    }
                }
            }
        }
        long nextId = lastId + 1;
        String id = String.format("%0" + nameBase.idLength() + "d", nextId);
        if (id.length() > nameBase.idLength()) {
            throw new ShanoirException("No subject name left for the subject name pattern of study \"" + targetStudy.getName()
                    + "\", please enter the subject name.", HttpStatus.UNPROCESSABLE_ENTITY.value());
        }
        String name = base + id;
        lastIdByNameBase.put(base, nextId);
        return name;
    }

    private Subject createNewSubjectInTargetStudy(Study targetStudy, Subject sourceSubject, String newSubjectName,
            Map<String, Tag> targetTagsByName, boolean withAMQP) throws ShanoirException {
        Subject clonedSubject = new Subject(sourceSubject, targetStudy);
        if (newSubjectName != null && !newSubjectName.trim().isEmpty()) {
            clonedSubject.setName(newSubjectName);
        }
        if (sourceSubject.getTags() != null) {
            clonedSubject.setTags(sourceSubject.getTags().stream()
                    .map(tag -> targetTagsByName.get(tag.getName()))
                    .collect(Collectors.toSet()));
        }
        clonedSubject = subjectService.create(clonedSubject, withAMQP);
        if (clonedSubject != null && clonedSubject.isPreclinical()) {
            createNewAnimalSubject(sourceSubject.getId(), clonedSubject.getId());
        }
        return clonedSubject;
    }

    /**
     * Creates the tags of the source subjects missing in the target study, then flushes so that every
     * tag has an id. Returns all the target study tags by name.
     */
    private Map<String, Tag> createTagsInTargetStudy(Collection<Subject> sourceSubjects, Study targetStudy) {
        Map<String, Tag> tagsByName = new HashMap<>();
        for (Tag tag : targetStudy.getTags()) {
            tagsByName.put(tag.getName(), tag);
        }
        for (Subject sourceSubject : sourceSubjects) {
            if (sourceSubject.getTags() == null) {
                continue;
            }
            for (Tag tag : sourceSubject.getTags()) {
                tagsByName.computeIfAbsent(tag.getName(), name -> {
                    Tag newTag = new Tag();
                    newTag.setName(name);
                    newTag.setColor(tag.getColor());
                    newTag.setStudy(targetStudy);
                    targetStudy.getTags().add(newTag);
                    return newTag;
                });
            }
        }
        entityManager.flush();
        return tagsByName;
    }

    private void createNewAnimalSubject(Long sourceSubjectId, Long targetSubjectId) throws MicroServiceCommunicationException {
        record CopyRequest(Long sourceId, Long targetId) { }
        try {
            rabbitTemplate.convertAndSend(
                    RabbitMQConfiguration.COPY_ANIMAL_SUBJECT_QUEUE,
                    objectMapper.writeValueAsString(new CopyRequest(sourceSubjectId, targetSubjectId)));
        } catch (AmqpException | JacksonException e) {
            throw new MicroServiceCommunicationException(
                    "Error while communicating with datasets MS to copy datasets to study.", e);
        }

    }

    private void addCentersInTargetStudy(List<Long> centerIds, Study targetStudy, ShanoirEvent event) throws ShanoirException {
        eventService.publishEvent(event, "Adding centers in target study...", 0f);
        addCentersToStudy(targetStudy, centerIds);
    }

    private void copyDatasetsToStudy(List<Long> datasetIds, Long studyId, Map<Long, IdName> subjectMapping, ShanoirEvent event) throws ShanoirException {
        try {
            copyDatasetsToStudy(datasetIds, studyId, subjectMapping, event.getId());
        } catch (MicroServiceCommunicationException e) {
            throw new ShanoirException("Error while copying datasets to target study.", e);
        }
    }

    private void addCentersToStudy(Study study, List<Long> centerIds) {
        List<StudyCenter> list = Optional.ofNullable(study.getStudyCenterList()).orElseGet(ArrayList::new);
        Set<Long> existing = list.stream()
                .map(sc -> sc.getCenter().getId())
                .collect(Collectors.toSet());
        for (Center center : centerRepository.findAllById(centerIds)) {
            if (existing.add(center.getId())) {
                StudyCenter sc = new StudyCenter();
                sc.setStudy(study);
                sc.setCenter(center);
                sc.setSubjectNamePrefix(null);
                list.add(sc);
            }
        }
        study.setStudyCenterList(list);
    }

    private void copyDatasetsToStudy(List<Long> datasetIds, Long studyId, Map<Long, IdName> subjectMapping, Long eventId) throws MicroServiceCommunicationException {
        // datasetIds order is : selected datasets in solr from top of the table to bottom
        // reverse that order so that the first dataset to be treated is the last selected in solr
        Collections.sort(datasetIds);
        RelatedDataset dto = new RelatedDataset();
        dto.setStudyId(studyId);
        dto.setDatasetIds(datasetIds);
        dto.setUserId(KeycloakUtil.getTokenUserId());
        dto.setUserRole(KeycloakUtil.getUserRole());
        dto.setEventId(eventId);
        dto.setSubjectMapping(subjectMapping);
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfiguration.COPY_DATASETS_TO_STUDY_QUEUE, objectMapper.writeValueAsString(dto));
        } catch (AmqpException | JacksonException e) {
            throw new MicroServiceCommunicationException(
                    "Error while communicating with datasets MS to copy datasets to study.", e);
        }
    }

}
