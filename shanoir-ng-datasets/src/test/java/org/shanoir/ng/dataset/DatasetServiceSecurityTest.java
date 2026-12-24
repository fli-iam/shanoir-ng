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

package org.shanoir.ng.dataset;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import static org.mockito.BDDMockito.given;
import org.mockito.Mockito;
import org.shanoir.ng.dataset.dto.DatasetForRights;
import org.shanoir.ng.dataset.modality.MrDataset;
import org.shanoir.ng.dataset.model.Dataset;
import org.shanoir.ng.dataset.model.DatasetRightsDTO;
import org.shanoir.ng.dataset.repository.DatasetRepository;
import org.shanoir.ng.dataset.service.DatasetAsyncService;
import org.shanoir.ng.dataset.service.DatasetService;
import org.shanoir.ng.datasetacquisition.model.DatasetAcquisition;
import org.shanoir.ng.datasetacquisition.repository.DatasetAcquisitionRepository;
import org.shanoir.ng.dicom.web.StudyInstanceUIDAndSubjectNameHandler;
import org.shanoir.ng.examination.model.Examination;
import org.shanoir.ng.examination.repository.ExaminationRepository;
import org.shanoir.ng.shared.event.ShanoirEventService;
import org.shanoir.ng.shared.exception.ShanoirException;
import org.shanoir.ng.shared.model.Study;
import org.shanoir.ng.shared.paging.PageImpl;
import org.shanoir.ng.shared.repository.StudyRepository;
import org.shanoir.ng.shared.security.rights.StudyUserRight;
import org.shanoir.ng.solr.service.SolrService;
import org.shanoir.ng.study.rights.StudyRightsService;
import org.shanoir.ng.study.rights.StudyUser;
import org.shanoir.ng.study.rights.StudyUserRightsRepository;
import org.shanoir.ng.study.rights.UserRights;
import org.shanoir.ng.study.rights.ampq.RabbitMqStudyUserService;
import org.shanoir.ng.utils.ModelsUtil;
import org.shanoir.ng.utils.Utils;
import static org.shanoir.ng.utils.assertion.AssertUtils.assertAccessAuthorized;
import static org.shanoir.ng.utils.assertion.AssertUtils.assertAccessDenied;
import org.shanoir.ng.utils.usermock.WithMockKeycloakUser;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * User security service test.
 *
 * @author jlouis
 *
 */

@SpringBootTest
@ActiveProfiles("test")
public class DatasetServiceSecurityTest {

    private static final long LOGGED_USER_ID = 2L;
    private static final long OTHER_USER_ID = 3L;
    private static final String LOGGED_USER_USERNAME = "logged";
    private static final long ENTITY_ID = 1L;

    @Autowired
    private DatasetService service;

    @Autowired
    private DatasetAsyncService asyncService;

    @MockitoBean
    private DatasetRepository datasetRepository;

    @MockitoBean
    private SolrService solrService;

    @MockitoBean
    private DatasetAcquisitionRepository datasetAcquisitionRepository;

    @MockitoBean
    private ExaminationRepository examinationRepository;

    @MockitoBean
    private StudyRightsService rightsService;

    @MockitoBean
    private StudyUserRightsRepository rightsRepository;

    @MockitoBean
    private StudyRepository studyRepository;

    @MockitoBean
    private ShanoirEventService shanoirEventService;

    @MockitoBean
    private StudyInstanceUIDAndSubjectNameHandler studyInstanceUIDHandler;

    @MockitoBean
    private ConnectionFactory connectionFactory;

    @MockitoBean
    private RabbitMqStudyUserService rabbitMqStudyUserService;

    private StudyUser su1 = new StudyUser();

    @Test
    @WithAnonymousUser
    public void testAsAnonymous() throws ShanoirException {
        given(rightsService.hasRightOnStudy(Mockito.anyLong(), Mockito.anyString())).willReturn(true);
        Set<Long> ids = Mockito.anySet();
        given(rightsService.hasRightOnStudies(ids, Mockito.anyString())).willReturn(ids);

        assertAccessDenied(service::findByIdWithProcessingAncestorsAndExaminationAndMetadata, ENTITY_ID);
        assertAccessDenied(service::findPage, PageRequest.of(0, 10));
        assertAccessDenied(service::create, mockDataset(null));
        assertAccessDenied(service::update, mockDataset(1L));
        assertAccessDenied(service::deleteById, ENTITY_ID);
    }

    @Test
    @WithMockKeycloakUser(id = LOGGED_USER_ID, username = LOGGED_USER_USERNAME, authorities = { "ROLE_USER" })
    public void testAsUser() throws ShanoirException {
        setCenterRightsContext();
        testFindOne();
        testFindAll();
        testFindPage();
        testCreate();
        testUpdate("ROLE_USER");
        testDelete("ROLE_USER");
    }

    @Test
    @WithMockKeycloakUser(id = LOGGED_USER_ID, username = LOGGED_USER_USERNAME, authorities = { "ROLE_EXPERT" })
    public void testAsExpert() throws ShanoirException {
        setCenterRightsContext();
        testFindOne();
        testFindAll();
        testFindPage();
        testCreate();
        testUpdate("ROLE_EXPERT");
        testDelete("ROLE_EXPERT");
    }

    @Test
    @WithMockKeycloakUser(id = LOGGED_USER_ID, username = LOGGED_USER_USERNAME, authorities = { "ROLE_ADMIN" })
    public void testAsAdmin() throws ShanoirException {
        assertAccessAuthorized(service::findByIdWithProcessingAncestorsAndExaminationAndMetadata, ENTITY_ID);
        assertAccessAuthorized(service::findPage, PageRequest.of(0, 10));
        assertAccessAuthorized(service::create, mockDataset(null));
        assertAccessAuthorized(service::update, mockDataset(1L));
        assertAccessAuthorized(service::deleteById, ENTITY_ID);
    }

    @Test
    @WithMockKeycloakUser(id = LOGGED_USER_ID, username = LOGGED_USER_USERNAME, authorities = { "ROLE_USER" })
    public void testFindByExaminationAsAnnotator() throws ShanoirException {
        setExaminationAnnotationContext(StudyUserRight.CAN_ANNOTATE);
        //findByExaminationId(Long)
        assertThat(service.findByExaminationId(1L)).extracting(Dataset::getId).containsExactlyInAnyOrder(1L, 5L);
        //findDatasetAndOutputByExaminationId(Long)
        assertThat(service.findDatasetAndOutputByExaminationId(1L)).extracting(Dataset::getId).containsExactlyInAnyOrder(1L, 5L);
    }

    @Test
    @WithMockKeycloakUser(id = LOGGED_USER_ID, username = LOGGED_USER_USERNAME, authorities = { "ROLE_USER" })
    public void testFindByExaminationAsReviewer() throws ShanoirException {
        setExaminationAnnotationContext(StudyUserRight.CAN_ANNOTATE_REVIEW);
        //findByExaminationId(Long)
        assertThat(service.findByExaminationId(1L)).extracting(Dataset::getId).containsExactlyInAnyOrder(1L, 5L, 6L);
        //findDatasetAndOutputByExaminationId(Long)
        assertThat(service.findDatasetAndOutputByExaminationId(1L)).extracting(Dataset::getId).containsExactlyInAnyOrder(1L, 5L, 6L);
    }

    @Test
    @WithMockKeycloakUser(id = LOGGED_USER_ID, username = LOGGED_USER_USERNAME, authorities = { "ROLE_USER" })
    public void testFindByExaminationAsStudyAdministrator() throws ShanoirException {
        setExaminationAnnotationContext(StudyUserRight.CAN_ADMINISTRATE);
        //findByExaminationId(Long)
        assertThat(service.findByExaminationId(1L)).extracting(Dataset::getId).containsExactlyInAnyOrder(1L, 5L, 6L);
        //findDatasetAndOutputByExaminationId(Long)
        assertThat(service.findDatasetAndOutputByExaminationId(1L)).extracting(Dataset::getId).containsExactlyInAnyOrder(1L, 5L, 6L);
    }

    @Test
    @WithMockKeycloakUser(id = LOGGED_USER_ID, username = LOGGED_USER_USERNAME, authorities = { "ROLE_ADMIN" })
    public void testFindByExaminationAsAdmin() throws ShanoirException {
        setExaminationAnnotationContext();
        //findByExaminationId(Long)
        assertThat(service.findByExaminationId(1L)).extracting(Dataset::getId).containsExactlyInAnyOrder(1L, 5L, 6L);
        //findDatasetAndOutputByExaminationId(Long)
        assertThat(service.findDatasetAndOutputByExaminationId(1L)).extracting(Dataset::getId).containsExactlyInAnyOrder(1L, 5L, 6L);
    }


    private void testFindOne() throws ShanoirException {
        //findById(Long)
        given(rightsService.hasRightOnStudy(1L, "CAN_ADMINISTRATE")).willReturn(false);
        assertAccessAuthorized(service::findByIdWithProcessingAncestorsAndExaminationAndMetadata, 1L);
        assertAccessDenied(service::findByIdWithProcessingAncestorsAndExaminationAndMetadata, 2L);
        assertAccessDenied(service::findByIdWithProcessingAncestorsAndExaminationAndMetadata, 3L);
        assertAccessDenied(service::findByIdWithProcessingAncestorsAndExaminationAndMetadata, 4L);
    }


    private void testFindAll() throws ShanoirException {
        //findByIdIn(List<Long>)
        assertThat(service.findByIdIn(Utils.toList(1L, 2L, 3L, 4L))).hasSize(1);
        assertThat(service.findByIdIn(Utils.toList(1L, 2L, 3L, 4L)).get(0).getId()).isEqualTo(1L);

        //findByAcquisition(Long)
        assertAccessAuthorized(service::findByAcquisition, 1L);
        assertThat(service.findByAcquisition(1L)).isNotEmpty();
        assertAccessDenied(service::findByAcquisition, 2L);
        assertAccessDenied(service::findByAcquisition, 3L);
        assertAccessDenied(service::findByAcquisition, 4L);

        //findByStudyId(Long)
        assertAccessAuthorized(service::findByStudyId, 1L);
        assertThat(service.findByStudyId(1L)).isNotEmpty();
        assertAccessAuthorized(service::findByStudyId, 2L);
        assertThat(service.findByStudyId(2L)).isNullOrEmpty();
        assertAccessDenied(service::findByStudyId, 3L);
    }

    private void testFindPage() {
        //findPage(Pageable)
        assertThat(service.findPage(PageRequest.of(0, 10))).hasSize(1);
    }


    private void testCreate() throws ShanoirException {
        //create(Dataset)
        MrDataset mrDs = mockDataset(null);
        mrDs.getDatasetAcquisition().getExamination().setStudy(new Study());
        mrDs.getDatasetAcquisition().getExamination().getStudy().setId(1L);
        mrDs.getDatasetAcquisition().getExamination().setCenterId(1L);
        given(rightsService.hasRightOnStudy(1L, "CAN_IMPORT")).willReturn(false);
        assertAccessDenied(service::create, mrDs);
        given(rightsService.hasRightOnStudy(1L, "CAN_IMPORT")).willReturn(true);
        assertAccessAuthorized(service::create, mrDs);
        mrDs.getDatasetAcquisition().getExamination().setCenterId(2L);
        assertAccessDenied(service::create, mrDs);
        mrDs.getDatasetAcquisition().getExamination().setStudy(new Study());
        mrDs.getDatasetAcquisition().getExamination().getStudy().setId(2L);
        assertAccessDenied(service::create, mrDs);
        mrDs.getDatasetAcquisition().getExamination().setStudy(new Study());
        mrDs.getDatasetAcquisition().getExamination().getStudy().setId(3L);
        assertAccessDenied(service::create, mrDs);
    }

    private void testUpdate(String role) throws ShanoirException {
        //update(Dataset)
        given(rightsService.hasRightOnStudy(1L, "CAN_ADMINISTRATE")).willReturn(true);
        if ("ROLE_USER".equals(role)) {
            assertAccessDenied(service::update, mockDataset(1L, 1L, 1L, 1L, 1L));
        } else if ("ROLE_EXPERT".equals(role)) {
            assertAccessAuthorized(service::update, mockDataset(1L, 1L, 1L, 1L, 1L));
            Dataset ds = mockDataset(100L, 1L, 1L, 2L, 1L);
            given(datasetRepository.findById(ds.getId())).willReturn(Optional.of(ds));
            DatasetRightsDTO drv = mockDatasetRightsDTO(100L, 2L, 1L);
            given(datasetRepository.findRightsDtoBaseById(ds.getId())).willReturn(drv);
            assertAccessDenied(service::update, ds);
        }
        assertAccessDenied(service::update, mockDataset(2L, 2L, 2L, 2L, 2L));
        assertAccessDenied(service::update, mockDataset(3L, 3L, 3L, 3L, 1L));
        assertAccessDenied(service::update, mockDataset(4L, 4L, 4L, 4L, 4L));
    }

    private void testDelete(String role) throws ShanoirException {
        setCenterRightsContext();
        //deleteDatasetFromPacs(Dataset)
        //deleteByIdIn(List<Long>)
        //deleteById(Long)

        if ("ROLE_USER".equals(role)) {
            given(rightsService.hasRightOnStudy(1L, "CAN_ADMINISTRATE")).willReturn(true);
            given(rightsService.hasRightOnStudies(Utils.toSet(1L), "CAN_ADMINISTRATE")).willReturn(Utils.toSet(1L));
            assertAccessDenied(service::deleteById, 1L);
            assertAccessDenied(service::deleteByIdIn, Utils.toList(1L, 2L, 3L, 4L));
            assertAccessDenied(service::deleteByIdIn, Utils.toList(1L, 3L));
        } else if ("ROLE_EXPERT".equals(role)) {
            given(rightsService.hasRightOnStudy(1L, "CAN_ADMINISTRATE")).willReturn(false);
            given(rightsService.hasRightOnStudies(Utils.toSet(1L), "CAN_ADMINISTRATE")).willReturn(Utils.toSet());
            su1.setStudyUserRights(Arrays.asList(StudyUserRight.CAN_SEE_ALL));

            assertAccessDenied(service::deleteById, 1L);
            assertAccessDenied(service::deleteByIdIn, Utils.toList(1L, 2L, 3L, 4L));
            assertAccessDenied(service::deleteByIdIn, Utils.toList(1L, 3L));

            given(rightsService.hasRightOnStudy(1L, "CAN_ADMINISTRATE")).willReturn(true);
            given(rightsService.hasRightOnStudies(Utils.toSet(1L), "CAN_ADMINISTRATE")).willReturn(Utils.toSet(1L));
            su1.setStudyUserRights(Arrays.asList(StudyUserRight.CAN_SEE_ALL, StudyUserRight.CAN_ADMINISTRATE));

            assertAccessAuthorized(service::deleteById, 1L);
            assertAccessDenied(service::deleteByIdIn, Utils.toList(1L, 2L, 3L, 4L));
            assertAccessDenied(service::deleteByIdIn, Utils.toList(1L, 3L));
        }
    }

    private MrDataset mockDataset(Long id) {
        MrDataset ds = ModelsUtil.createMrDataset();
        ds.setId(id);
        return ds;
    }

    private MrDataset mockDataset(Long id, Long dsAcqId, Long examId, Long centerId, Long studyId) {
        MrDataset ds = ModelsUtil.createMrDataset();
        ds.setId(id);
        ds.setStudyId(studyId);
        ds.setDatasetAcquisition(mockDsAcq(dsAcqId, examId, centerId, studyId));
        return ds;
    }

    private DatasetRightsDTO mockDatasetRightsDTO(Long id, Long centerId, Long studyId) {

        DatasetRightsDTO view = new DatasetRightsDTO(
                id,
                centerId,
                studyId,
                studyId,
                Set.of(new DatasetRightsDTO.StudyIdDTO(studyId))
        );
        return view;
    }

    private DatasetAcquisition mockDsAcq(Long id, Long examId, Long centerId, Long studyId) {
        DatasetAcquisition dsA = ModelsUtil.createDatasetAcq();
        dsA.setId(id);
        dsA.setExamination(mockExam(examId, centerId, studyId));
        return dsA;
    }

    private Examination mockExam(Long id, Long centerId, Long studyId) {
        Examination exam = mockExam(id);
        exam.setCenterId(centerId);
        exam.setStudy(mockStudy(studyId));
        return exam;
    }

    private Examination mockExam(Long id) {
        Examination exam = ModelsUtil.createExamination();
        exam.setId(id);
        exam.setInstrumentBasedAssessmentList(new ArrayList<>());
        return exam;
    }

    private Study mockStudy(Long id) {
        Study study = new Study();
        study.setId(id);
        study.setName("");
        study.setRelatedDatasets(new ArrayList<>());
        study.setSubjectList(new ArrayList<>());
        study.setTags(new ArrayList<>());
        return study;
    }

    private void setExaminationAnnotationContext(StudyUserRight... rights) {
        setCenterRightsContext();
        // has CAN_SEE_ALL and the given rights on [study 1, center 1]
        StudyUser su = new StudyUser();
        su.setStudyId(1L);
        List<StudyUserRight> studyUserRights = new ArrayList<>(List.of(StudyUserRight.CAN_SEE_ALL));
        studyUserRights.addAll(Arrays.asList(rights));
        su.setStudyUserRights(studyUserRights);
        su.setCenterIds(Arrays.asList(new Long[]{1L}));
        given(rightsService.getUserRights()).willReturn(new UserRights(Arrays.asList(su)));
        // dataset 1 has no owner
        Dataset noOwner = mockDataset(1L, 1L, 1L, 1L, 1L);
        // dataset 5 is owned by the logged user
        Dataset own = mockDataset(5L, 1L, 1L, 1L, 1L);
        own.setUserId(LOGGED_USER_ID);
        // dataset 6 is owned by another user
        Dataset other = mockDataset(6L, 1L, 1L, 1L, 1L);
        other.setUserId(OTHER_USER_ID);
        // exam 1 holds datasets 1, 5 and 6
        List<Dataset> datasets = List.of(noOwner, own, other);
        List<Long> ids = List.of(1L, 5L, 6L);
        given(datasetRepository.findByExaminationIdWithProcessingAncestorsAndExamination(1L)).willAnswer(i -> new ArrayList<>(datasets));
        given(datasetRepository.findDatasetAndOutputByExaminationId(1L)).willReturn(ids);
        given(datasetRepository.findByIdsWithProcessingAncestorsAndExamination(ids)).willAnswer(i -> new ArrayList<>(datasets));
        given(datasetRepository.findByIdsWithProcessingAncestors(ids)).willReturn(datasets);
    }

    private void setCenterRightsContext() {
        /**
         * -> study 1 [CAN_SEE_ALL]
         *     -> subject 1
         *         -> center 1 [HAS_RIGHTS]
         *             -> exam 1
         *                 -> dataset acq 1
         *                     -> dataset 1
         *         -> center 3 [no_rights]
         *             -> exam 3
         *                 -> dataset acq 3
         *                     -> dataset 3
         * -> study 2 [CAN_SEE_ALL]
         *     -> subject 2
         *         -> center 2 [no_rights]
         *             -> exam 2
         *                 -> dataset acq 2
         *                     -> dataset 2
         * -> study 4 [no_rights]
         *     -> subject 4
         *         -> center 4
         *             -> exam 4
         *                 -> dataset acq 4
         *                     -> dataset 4
         */

        given(rightsService.hasRightOnCenter(Mockito.anyLong(), Mockito.anyLong())).willReturn(false);
        // has right on study 1
        given(rightsService.hasRightOnStudy(1L, "CAN_SEE_ALL")).willReturn(true);
        given(rightsService.hasRightOnStudy(1L, "CAN_DOWNLOAD")).willReturn(true);
        // has right on [study 1, center 1]
        given(rightsService.hasRightOnCenter(1L, 1L)).willReturn(true);
        Set<Long> studyIds1 = new HashSet<Long>(); studyIds1.add(1L);
        given(rightsService.hasRightOnCenter(studyIds1, 1L)).willReturn(true);
        // does not have right on [study 1, center 3]
        given(rightsService.hasRightOnCenter(1L, 3L)).willReturn(false);
        given(rightsService.hasRightOnCenter(studyIds1, 3L)).willReturn(false);

        // has right on study 2
        given(rightsService.hasRightOnStudy(2L, "CAN_SEE_ALL")).willReturn(true);
        // does not have right on [study 2, center 2]
        given(rightsService.hasRightOnCenter(2L, 2L)).willReturn(false);
        Set<Long> studyIds2 = new HashSet<Long>(); studyIds2.add(2L);
        given(rightsService.hasRightOnCenter(studyIds2, 2L)).willReturn(false);

        // does not have right on study 4
        given(rightsService.hasRightOnStudy(4L, "CAN_SEE_ALL")).willReturn(false);

        // has rights on studies 1 & 2
        given(rightsService.hasRightOnStudies(Mockito.anySet(), Mockito.anyString())).willReturn(new HashSet<>(Arrays.asList(new Long[]{1L, 2L})));

        // exam 1 is in center 1
        Examination exam1 = mockExam(1L, 1L, 1L);
        given(examinationRepository.findById(1L)).willReturn(Optional.of(exam1));
        // exam 2 is in center 2
        Examination exam2 = mockExam(2L, 2L, 2L);
        given(examinationRepository.findById(2L)).willReturn(Optional.of(exam2));
        // exam 3 is in center 3
        Examination exam3 = mockExam(3L, 3L, 1L);
        given(examinationRepository.findById(3L)).willReturn(Optional.of(exam3));
        // exam 4 is in center 4
        Examination exam4 = mockExam(4L, 4L, 4L);
        given(examinationRepository.findById(4L)).willReturn(Optional.of(exam4));
        // exam 1 & 3 are in study 1 > subject 1 (but in different centers)
        given(examinationRepository.findBySubjectIdAndStudy_Id(1L, 1L)).willReturn(Utils.toList(exam1, exam3));
        given(examinationRepository.findBySubjectId(1L)).willReturn(Utils.toList(exam1, exam3));
        // exam 2 is in study 2 > subject 2
        given(examinationRepository.findBySubjectIdAndStudy_Id(2L, 2L)).willReturn(Utils.toList(exam2));
        given(examinationRepository.findBySubjectId(2L)).willReturn(Utils.toList(exam2));
        //exam 4 is in study 4 > subject 4
        given(examinationRepository.findBySubjectIdAndStudy_Id(4L, 4L)).willReturn(Utils.toList(exam4));
        given(examinationRepository.findBySubjectId(4L)).willReturn(Utils.toList(exam4));
        //given(examinationRepository.findByPreclinicalAndStudyIdIn(Mockito.anyBoolean(), Mockito.anyList(), Mockito.any(Pageable.class))).willReturn(new PageImpl<>(Utils.toList(exam1)));

        given(examinationRepository.findByStudy_Id(1L)).willReturn(Utils.toList(exam1, exam3));
        given(examinationRepository.findByStudy_Id(2L)).willReturn(Utils.toList(exam2));


        DatasetAcquisition dsAcq1 = mockDsAcq(1L, 1L, 1L, 1L);
        given(datasetAcquisitionRepository.findById(1L)).willReturn(Optional.of(dsAcq1));
        given(datasetAcquisitionRepository.findByStudyCardId(1L)).willReturn(Utils.toList(dsAcq1));
        DatasetAcquisition dsAcq3 = mockDsAcq(3L, 3L, 3L, 1L);
        given(datasetAcquisitionRepository.findById(3L)).willReturn(Optional.of(dsAcq3));
        given(datasetAcquisitionRepository.findByStudyCardId(3L)).willReturn(Utils.toList(dsAcq3));
        DatasetAcquisition dsAcq2 = mockDsAcq(2L, 2L, 2L, 2L);
        given(datasetAcquisitionRepository.findById(2L)).willReturn(Optional.of(dsAcq2));
        given(datasetAcquisitionRepository.findByStudyCardId(2L)).willReturn(Utils.toList(dsAcq2));
        DatasetAcquisition dsAcq4 = mockDsAcq(4L, 4L, 4L, 4L);
        given(datasetAcquisitionRepository.findById(4L)).willReturn(Optional.of(dsAcq4));
        given(datasetAcquisitionRepository.findByStudyCardId(4L)).willReturn(Utils.toList(dsAcq4));

        // study 1
        Study study1 = mockStudy(1L);
        given(studyRepository.findById(1L)).willReturn(Optional.of(study1));
        // study 2
        Study study2 = mockStudy(2L);
        given(studyRepository.findById(2L)).willReturn(Optional.of(study2));
        // study 4
        Study study4 = mockStudy(4L);
        given(studyRepository.findById(2L)).willReturn(Optional.of(study4));

        // dataset 1
        Dataset dataset1 = mockDataset(1L, 1L, 1L, 1L, 1L);
        given(datasetRepository.findById(1L)).willReturn(Optional.of(dataset1));
        given(datasetRepository.findByIdWithProcessingAncestorsAndExaminationAndMetadata(1L)).willReturn(Optional.of(dataset1));
        given(datasetRepository.findByIdWithExaminationRelationsAndRelatedStudies(1L)).willReturn(dataset1);
        given(datasetRepository.findByAcquisitionIdWithProcessingAncestorsAndExamination(1L)).willReturn(Utils.toList(dataset1));
        DatasetRightsDTO drv1 = mockDatasetRightsDTO(1L, 1L, 1L);
        given(datasetRepository.findRightsDtoBaseById(dataset1.getId())).willReturn(drv1);
        exam1.setDatasetAcquisitions(Utils.toList(dsAcq1));
        dsAcq1.setDatasets(Arrays.asList(new Dataset[]{dataset1}));
        // dataset 2
        Dataset dataset2 = mockDataset(2L, 2L, 2L, 2L, 3L);
        given(datasetRepository.findById(2L)).willReturn(Optional.of(dataset2));
        given(datasetRepository.findByIdWithProcessingAncestorsAndExaminationAndMetadata(2L)).willReturn(Optional.of(dataset2));
        given(datasetRepository.findByIdWithExaminationRelationsAndRelatedStudies(2L)).willReturn(dataset2);
        given(datasetRepository.findByAcquisitionIdWithProcessingAncestorsAndExamination(2L)).willReturn(Utils.toList(dataset2));
        DatasetRightsDTO drv2 = mockDatasetRightsDTO(2L, 2L, 3L);
        given(datasetRepository.findRightsDtoBaseById(dataset2.getId())).willReturn(drv2);
        exam2.setDatasetAcquisitions(Utils.toList(dsAcq2));
        dsAcq2.setDatasets(Arrays.asList(new Dataset[]{dataset2}));
        // dataset 3
        Dataset dataset3 = mockDataset(3L, 3L, 3L, 3L, 1L);
        given(datasetRepository.findById(3L)).willReturn(Optional.of(dataset3));
        given(datasetRepository.findByIdWithProcessingAncestorsAndExaminationAndMetadata(3L)).willReturn(Optional.of(dataset3));
        given(datasetRepository.findByIdWithExaminationRelationsAndRelatedStudies(3L)).willReturn(dataset3);
        given(datasetRepository.findByAcquisitionIdWithProcessingAncestorsAndExamination(3L)).willReturn(Utils.toList(dataset3));
        DatasetRightsDTO drv3 = mockDatasetRightsDTO(3L, 3L, 1L);
        given(datasetRepository.findRightsDtoBaseById(dataset3.getId())).willReturn(drv3);
        exam3.setDatasetAcquisitions(Utils.toList(dsAcq3));
        dsAcq3.setDatasets(Arrays.asList(new Dataset[]{dataset3}));
        // dataset 4
        Dataset dataset4 = mockDataset(4L, 4L, 4L, 4L, 4L);
        given(datasetRepository.findById(4L)).willReturn(Optional.of(dataset4));
        given(datasetRepository.findByIdWithProcessingAncestorsAndExaminationAndMetadata(4L)).willReturn(Optional.of(dataset4));
        given(datasetRepository.findByIdWithExaminationRelationsAndRelatedStudies(4L)).willReturn(dataset4);
        given(datasetRepository.findByAcquisitionIdWithProcessingAncestorsAndExamination(4L)).willReturn(Utils.toList(dataset4));
        DatasetRightsDTO drv4 = mockDatasetRightsDTO(4L, 4L, 4L);
        given(datasetRepository.findRightsDtoBaseById(dataset4.getId())).willReturn(drv4);
        exam4.setDatasetAcquisitions(Utils.toList(dsAcq4));
        dsAcq4.setDatasets(Arrays.asList(new Dataset[]{dataset4}));

        su1 = new StudyUser();
        su1.setStudyId(1L);
        su1.setStudyUserRights(Arrays.asList(StudyUserRight.CAN_SEE_ALL));
        su1.setCenterIds(Arrays.asList(new Long[]{1L}));
        given(rightsService.getUserRights()).willReturn(new UserRights(Arrays.asList(su1)));
        given(datasetRepository.findRelatedStudyIds(Mockito.anyLong())).willReturn(Set.of());
        given(rightsRepository.findByUserId(LOGGED_USER_ID)).willReturn(Arrays.asList(new StudyUser[]{su1}));
        given(rightsRepository.findAllByUserId(LOGGED_USER_ID)).willReturn(Optional.of(Arrays.asList(new StudyUser[]{su1})));

        given(datasetRepository.findAll(Mockito.any(Pageable.class))).willReturn(new PageImpl<>(Arrays.asList(new Dataset[]{dataset1, dataset3})));
        given(datasetRepository.findAll()).willReturn(Utils.toList(dataset1, dataset2, dataset3, dataset4));
        given(rightsRepository.findDistinctStudyIdByUserId(LOGGED_USER_ID, StudyUserRight.CAN_SEE_ALL.getId())).willReturn(Arrays.asList(1L, 2L));
        given(datasetRepository.findByStudyIdsWithProcessingAncestorsAndExamination(Arrays.asList(1L, 2L), PageRequest.of(0, 10).getSort())).willReturn(Arrays.asList(dataset1, dataset2, dataset3));
        given(datasetRepository.findByStudyIdsWithProcessingAncestorsAndExamination(Arrays.asList(1L), PageRequest.of(0, 10).getSort())).willReturn(Arrays.asList(dataset1));
        given(datasetRepository.findByDatasetAcquisition_Examination_Study_Id(1L)).willReturn(new PageImpl<>((Arrays.asList(new Dataset[]{dataset1, dataset3}))));

        given(datasetRepository.findAllById(Utils.toList(1L))).willReturn(Utils.toList(dataset1));
        given(datasetRepository.findAllById(Utils.toList(1L, 3L))).willReturn(Utils.toList(dataset1, dataset3));
        given(datasetRepository.findAllById(Utils.toList(1L, 2L))).willReturn(Utils.toList(dataset1, dataset2));
        given(datasetRepository.findAllById(Utils.toList(2L))).willReturn(Utils.toList(dataset2));
        given(datasetRepository.findAllById(Utils.toList(3L))).willReturn(Utils.toList(dataset3));
        given(datasetRepository.findAllById(Utils.toList(4L))).willReturn(Utils.toList(dataset4));
        given(datasetRepository.findAllById(Utils.toList(1L, 2L, 3L, 4L))).willReturn(Utils.toList(dataset1, dataset2, dataset3, dataset4));

        given(datasetRepository.findByDatasetAcquisitionId(1L)).willReturn(Utils.toList(dataset1));
        given(datasetRepository.findByDatasetAcquisitionId(2L)).willReturn(Utils.toList(dataset2));
        given(datasetRepository.findByDatasetAcquisitionId(3L)).willReturn(Utils.toList(dataset3));
        given(datasetRepository.findByDatasetAcquisitionId(4L)).willReturn(Utils.toList(dataset4));

        given(datasetRepository.findByIdsWithProcessingAncestorsAndExamination(Utils.toList(1L, 2L, 3L, 4L))).willReturn(Utils.toList(dataset1, dataset2, dataset3, dataset4));
        given(datasetRepository.findByIdsWithProcessingAncestors(Utils.toList(1L, 2L, 3L, 4L))).willReturn(Utils.toList(dataset1, dataset2, dataset3, dataset4));

        // rights
        given(datasetRepository.findDatasetsForRights(Utils.toList(1L))).willReturn(Utils.toList(new DatasetForRights(1L, 1L, 1L, new HashSet())));
        given(datasetRepository.findDatasetsForRights(Utils.toList(2L))).willReturn(Utils.toList(new DatasetForRights(2L, 2L, 3L, new HashSet())));
        given(datasetRepository.findDatasetsForRights(Utils.toList(3L))).willReturn(Utils.toList(new DatasetForRights(3L, 3L, 1L, new HashSet())));
        given(datasetRepository.findDatasetsForRights(Utils.toList(4L))).willReturn(Utils.toList(new DatasetForRights(4L, 4L, 4L, new HashSet())));
        given(datasetRepository.findDatasetsForRights(Utils.toList(1L, 3L))).willReturn(Utils.toList(new DatasetForRights(1L, 1L, 1L, new HashSet()), new DatasetForRights(3L, 3L, 1L, new HashSet())));
        given(datasetRepository.findDatasetsForRights(Utils.toList(1L, 2L))).willReturn(Utils.toList(new DatasetForRights(1L, 1L, 1L, new HashSet()), new DatasetForRights(2L, 2L, 3L, new HashSet())));
        given(datasetRepository.findDatasetsForRights(Utils.toList(1L, 2L, 3L, 4L))).willReturn(Utils.toList(new DatasetForRights(1L, 1L, 1L, new HashSet()), new DatasetForRights(2L, 2L, 3L, new HashSet()), new DatasetForRights(3L, 3L, 1L, new HashSet()), new DatasetForRights(4L, 4L, 4L, new HashSet())));
    }
}
