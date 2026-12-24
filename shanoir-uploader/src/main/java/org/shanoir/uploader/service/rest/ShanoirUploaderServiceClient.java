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

package org.shanoir.uploader.service.rest;

import java.io.File;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.HttpStatus;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.net.URIBuilder;
import org.dcm4che3.data.Attributes;
import org.dcm4che3.io.DicomInputStream;
import org.json.JSONObject;
import org.shanoir.ng.datasetacquisition.model.DatasetAcquisition;
import org.shanoir.ng.importer.model.EegImportJob;
import org.shanoir.ng.importer.model.ImportJobBase;
import org.shanoir.ng.importer.model.ImportJobStatus;
import org.shanoir.ng.shared.dicom.EquipmentDicom;
import org.shanoir.ng.shared.dicom.InstitutionDicom;
import org.shanoir.ng.studycard.dto.QualityCardResult;
import org.shanoir.ng.studycard.model.QualityCard;
import org.shanoir.ng.utils.KeycloakUtil;
import org.shanoir.uploader.ShUpConfig;
import org.shanoir.uploader.model.dto.StudyCardOnStudyResultDTO;
import org.shanoir.uploader.model.rest.AcquisitionEquipment;
import org.shanoir.uploader.model.rest.Center;
import org.shanoir.uploader.model.rest.DatasetLight;
import org.shanoir.uploader.model.rest.DatasetsImportStatus;
import org.shanoir.uploader.model.rest.Examination;
import org.shanoir.uploader.model.rest.IdList;
import org.shanoir.uploader.model.rest.Manufacturer;
import org.shanoir.uploader.model.rest.ManufacturerModel;
import org.shanoir.uploader.model.rest.Study;
import org.shanoir.uploader.model.rest.StudyCard;
import org.shanoir.uploader.model.rest.StudyUser;
import org.shanoir.uploader.model.rest.Subject;
import org.shanoir.uploader.utils.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import tools.jackson.core.JacksonException;

/**
 *
 * Service layer for REST services of Shanoir.
 *
 * @author mkain
 *
 */
@Component
public class ShanoirUploaderServiceClient {

    private static final Logger LOG = LoggerFactory.getLogger(ShanoirUploaderServiceClient.class);

    public static final String SHANOIR_SERVER_URL = "shanoir.server.url";

    private static final String SERVICE_STUDIES_CREATE = "service.studies.create";

    private static final String SERVICE_STUDIES = "service.studies.find";

    private static final String SERVICE_STUDIES_NAMES_CENTERS = "service.studies.find.names.centers";

    private static final String SERVICE_STUDIES_PUBLIC_DATA = "service.studies.find.public.data";

    private static final String SERVICE_STUDY_APPROVE = "service.studies.study.approve";

    private static final String SERVICE_STUDY_USER = "service.studies.study.user";

    private static final String SERVICE_STUDYCARDS_CREATE = "service.studycards.create";

    private static final String SERVICE_STUDYCARDS = "service.studycards.find";

    private static final String SERVICE_STUDYCARDS_FIND_BY_STUDY_IDS = "service.studycards.find.by.study.ids";

    private static final String SERVICE_STUDYCARDS_APPLY_ON_STUDY = "service.studycards.apply.on.study";
    
    private static final String SERVICE_QUALITYCARDS_CREATE = "service.qualitycards.create";

    private static final String SERVICE_QUALITYCARDS_APPLY_ON_STUDY = "service.qualitycards.apply.on.study";

    private static final String SERVICE_QUALITYCARDS_TEST_ON_STUDY = "service.qualitycards.test.on.study";

    private static final String SERVICE_QUALITYCARDS_FIND_BY_STUDY_ID = "service.qualitycards.find.by.study.id";

    private static final String SERVICE_CENTERS_CREATE = "service.centers.create";

    private static final String SERVICE_CENTERS_FIND_OR_CREATE_BY_INSTITUTION_DICOM = "service.centers.find.or.create.by.institution.dicom";

    private static final String SERVICE_CENTERS_FIND_BY_STUDY_ID = "service.centers.find.by.study.id";

    private static final String SERVICE_ACQUISITION_EQUIPMENTS = "service.acquisition.equipments";

    private static final String SERVICE_ACQUISITION_EQUIPMENTS_BY_SERIAL_NUMBER = "service.acquisition.equipments.by.serial.number";

    private static final String SERVICE_ACQUISITION_EQUIPMENTS_BY_EQUIPMENT_DICOM = "service.acquisition.equipments.find.or.create.by.equipment.dicom";

    private static final String SERVICE_MANUFACTURER_MODELS = "service.manufacturer.models";

    private static final String SERVICE_MANUFACTURERS = "service.manufacturers";

    private static final String SERVICE_SUBJECTS = "service.subjects.find";

    private static final String SERVICE_SUBJECTS_FIND_BY_STUDY_ID_AND_IDENTIFIER = "service.subjects.find.by.study.id.and.identifier";

    private static final String SERVICE_SUBJECTS_FIND_BY_NAME_AND_STUDY = "service.subjects.find.by.identifier";

    private static final String SERVICE_ACQUISITIONS = "service.acquisitions.find";

    private static final String SERVICE_DATASETS = "service.datasets";

    private static final String SERVICE_DATASETS_DICOM_WEB_STUDIES = "service.datasets.dicom.web.studies";
    
    private static final String SERVICE_DATASETS_IMPORT_STATUS = "service.datasets.import.status";
    
    private static final String SERVICE_DATASETS_FIND_BY_EXAMINATION = "service.datasets.find.by.examination";

    private static final String SERVICE_SUBJECTS_CREATE = "service.subjects.create";

    private static final String SERVICE_KEYS_FIND_VALUE = "service.keys.find.value";

    private static final String SERVICE_EXAMINATIONS_CREATE = "service.examinations.create";

    private static final String SERVICE_EXAMINATIONS_DELETE = "service.examinations.delete";

    private static final String SERVICE_IMPORTER_CREATE_TEMP_DIR = "service.importer.create.temp.dir";

    private static final String SERVICE_IMPORTER_START_IMPORT_JOB = "service.importer.start.import.job";

    private static final String SERVICE_IMPORTER_STATUS = "service.importer.status";

    private static final String SERVICE_IMPORTER_UPLOAD_DICOM = "service.importer.upload.dicom";

    private static final String SERVICE_IMPORTER_UPLOAD_MULTIPLE_DICOM = "service.importer.upload.multiple.dicom";

    private static final String SERVICE_IMPORTER_UPLOAD_EEG = "service.importer.upload.eeg";

    private static final String SERVICE_IMPORTER_ANALYZE_EEG = "service.importer.analyze.eeg";

    private static final String SERVICE_IMPORTER_START_IMPORT_EEG_JOB = "service.importer.start.import.eeg.job";

    private static final String SERVICE_IMPORTER_BIDS = "service.importer.bids";

    private static final String SERVICE_EXAMINATIONS_BY_SUBJECT_ID = "service.examinations.find.by.subject.id";

    private static final String SERVICE_EXAMINATIONS = "service.examinations.find";

    private static final String SERVICE_SUBJECTS_BY_STUDY_ID = "service.subjects.by.study.id";

    private HttpService httpService;

    private String serverURL;

    private String serviceURLStudiesCreate;

    private String serviceURLStudiesFind;

    private String serviceURLStudiesFindNamesAndCenters;

    private String serviceURLStudiesFindPublicData;

    private String serviceURLStudyApprove;

    private String serviceURLStudyUser;

    private String serviceURLStudyCardsCreate;

    private String serviceURLStudyCardsFind;

    private String serviceURLStudyCardsByStudyIds;

    private String serviceURLStudyCardsApplyOnStudy;
    
    private String serviceURLQualityCardsCreate;

    private String serviceURLQualityCardsApplyOnStudy;

    private String serviceURLQualityCardsTestOnStudy;

    private String serviceURLQualityCardsByStudyId;

    private String serviceURLCentersCreate;

    private String serviceURLCentersFindByStudyId;

    private String serviceURLCentersFindOrCreateByInstitutionDicom;

    private String serviceURLAcquisitionEquipments;

    private String serviceURLAcquisitionEquipmentsBySerialNumber;

    private String serviceURLAcquisitionEquipmentsFindOrCreateByEquipmentDicom;

    private String serviceURLManufacturerModels;

    private String serviceURLManufacturers;

    private String serviceURLSubjectsCreate;

    private String serviceURLSubjectsFind;

    private String serviceURLKeysFindValue;

    private String serviceURLSubjectsFindByStudyIdAndIdentifier;

    private String serviceURLSubjectsFindBySubjectNameAndStudy;

    private String serviceURLDatasets;

    private String serviceURLDatasetsImportStatus;

    private String serviceURLDatasetsFindByExamination;

    private String serviceURLImporterBids;
    
    private String serviceURLDatasetsDicomWebStudies;

    private String serviceURLExaminationsCreate;

    private String serviceURLExaminationsDelete;

    private String serviceURLImporterCreateTempDir;

    private String serviceURLImporterStartImportJob;

    private String serviceURLImporterStatus;

    private String serviceURLImporterUploadDicom;

    private String serviceURLImporterUploadMultipleDicom;

    private String serviceURLImporterUploadEeg;

    private String serviceURLImporterAnalyzeEeg;

    private String serviceURLImporterStartImportEegJob;

    private String serviceURLExaminationsBySubjectId;

    private String serviceURLExaminationsFind;

    private String serviceURLAcquisitionsFind;

    private String serviceURLSubjectsByStudyId;

    private Map<Integer, String> apiResponseMessages;

    private Long userId;

    private String userName;

    private String accessToken;

    public void configure() {
        apiResponseMessages = new HashMap<Integer, String>();
        apiResponseMessages.put(200, "ok");
        apiResponseMessages.put(204, "no item found");
        apiResponseMessages.put(401, "unauthorized");
        apiResponseMessages.put(403, "forbidden");
        apiResponseMessages.put(500, "unexpected error");
        this.serverURL = ShUpConfig.profileProperties.getProperty(SHANOIR_SERVER_URL);

        this.serviceURLStudiesCreate = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_STUDIES_CREATE);
        this.serviceURLStudiesFind = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_STUDIES);
        this.serviceURLStudiesFindNamesAndCenters = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_STUDIES_NAMES_CENTERS);
        this.serviceURLStudiesFindPublicData = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_STUDIES_PUBLIC_DATA);
        this.serviceURLStudyApprove = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_STUDY_APPROVE);
        this.serviceURLStudyUser = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_STUDY_USER);
        this.serviceURLStudyCardsCreate = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_STUDYCARDS_CREATE);
        this.serviceURLStudyCardsFind = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_STUDYCARDS);
        this.serviceURLStudyCardsByStudyIds = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_STUDYCARDS_FIND_BY_STUDY_IDS);
        this.serviceURLStudyCardsApplyOnStudy = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_STUDYCARDS_APPLY_ON_STUDY);
        this.serviceURLQualityCardsCreate = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_QUALITYCARDS_CREATE);
        this.serviceURLQualityCardsApplyOnStudy = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_QUALITYCARDS_APPLY_ON_STUDY);
        this.serviceURLQualityCardsTestOnStudy = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_QUALITYCARDS_TEST_ON_STUDY);
        this.serviceURLQualityCardsByStudyId = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_QUALITYCARDS_FIND_BY_STUDY_ID);
        this.serviceURLCentersCreate = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_CENTERS_CREATE);
        this.serviceURLCentersFindByStudyId = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_CENTERS_FIND_BY_STUDY_ID);
        this.serviceURLCentersFindOrCreateByInstitutionDicom = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_CENTERS_FIND_OR_CREATE_BY_INSTITUTION_DICOM);
        this.serviceURLAcquisitionEquipments = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_ACQUISITION_EQUIPMENTS);
        this.serviceURLAcquisitionEquipmentsBySerialNumber = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_ACQUISITION_EQUIPMENTS_BY_SERIAL_NUMBER);
        this.serviceURLAcquisitionEquipmentsFindOrCreateByEquipmentDicom = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_ACQUISITION_EQUIPMENTS_BY_EQUIPMENT_DICOM);
        this.serviceURLManufacturerModels = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_MANUFACTURER_MODELS);
        this.serviceURLManufacturers = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_MANUFACTURERS);
        this.serviceURLSubjectsFindByStudyIdAndIdentifier = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_SUBJECTS_FIND_BY_STUDY_ID_AND_IDENTIFIER);
        this.serviceURLSubjectsFindBySubjectNameAndStudy = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_SUBJECTS_FIND_BY_NAME_AND_STUDY);
        this.serviceURLDatasets = this.serverURL + ShUpConfig.endpointProperties.getProperty(SERVICE_DATASETS);
        this.serviceURLDatasetsDicomWebStudies = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_DATASETS_DICOM_WEB_STUDIES);
        this.serviceURLDatasetsImportStatus = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_DATASETS_IMPORT_STATUS);
        this.serviceURLDatasetsFindByExamination = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_DATASETS_FIND_BY_EXAMINATION);
        this.serviceURLSubjectsCreate = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_SUBJECTS_CREATE);
        this.serviceURLSubjectsFind = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_SUBJECTS);
        this.serviceURLKeysFindValue = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_KEYS_FIND_VALUE);
        this.serviceURLExaminationsCreate = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_EXAMINATIONS_CREATE);
        this.serviceURLExaminationsDelete = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_EXAMINATIONS_DELETE);
        this.serviceURLImporterCreateTempDir = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_IMPORTER_CREATE_TEMP_DIR);
        this.serviceURLImporterStartImportJob = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_IMPORTER_START_IMPORT_JOB);
        this.serviceURLImporterStatus = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_IMPORTER_STATUS);
        this.serviceURLImporterUploadDicom = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_IMPORTER_UPLOAD_DICOM);
        this.serviceURLImporterUploadMultipleDicom = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_IMPORTER_UPLOAD_MULTIPLE_DICOM);
        this.serviceURLImporterUploadEeg = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_IMPORTER_UPLOAD_EEG);
        this.serviceURLImporterAnalyzeEeg = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_IMPORTER_ANALYZE_EEG);
        this.serviceURLImporterStartImportEegJob = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_IMPORTER_START_IMPORT_EEG_JOB);
        this.serviceURLImporterBids = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_IMPORTER_BIDS);
        this.serviceURLExaminationsBySubjectId = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_EXAMINATIONS_BY_SUBJECT_ID);
        this.serviceURLExaminationsFind = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_EXAMINATIONS);
        this.serviceURLAcquisitionsFind = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_ACQUISITIONS);
        this.serviceURLSubjectsByStudyId = this.serverURL
                + ShUpConfig.endpointProperties.getProperty(SERVICE_SUBJECTS_BY_STUDY_ID);

        this.httpService = new HttpService(this);

        LOG.debug("ShanoirUploaderService successfully initialized.");
    }

    /**
     * We use separate HttpService here, as the proxy test comes before the profile
     * selection, where we learn later the final address of the Shanoir server to
     * communicate with.
     *
     * @param testURL
     * @return
     * @throws IOException
     */
    public static int testProxy(String testURL) throws Exception {
        int code = 0;
        long startTime = System.currentTimeMillis();
        HttpService httpService = new HttpService(testURL);
        try (CloseableHttpResponse response = httpService.get(testURL)) {
            long stopTime = System.currentTimeMillis();
            long elapsedTime = stopTime - startTime;
            LOG.info("Proxy test with URL: " + testURL + ", duration: " + elapsedTime + "ms.");
            if (response != null) {
                code = response.getCode();
            }
            httpService.closeHttpClient();
            return code;
        }
    }

    public String loginWithKeycloakForToken(String username, String password) throws Exception {
        String keycloakURL = this.serverURL + "/auth/realms/shanoir-ng/protocol/openid-connect/token";
        try {
            final StringBuilder postBody = new StringBuilder();
            postBody.append("client_id=shanoir-uploader");
            postBody.append("&grant_type=password");
            postBody.append("&username=").append(URLEncoder.encode(username, "UTF-8"));
            postBody.append("&password=").append(URLEncoder.encode(password, "UTF-8"));
            postBody.append("&scope=offline_access");
            try (CloseableHttpResponse response = httpService.post(keycloakURL, postBody.toString(), true);) {
                if (response == null) {
                    LOG.error("Error while asking authentification token from: " + keycloakURL);
                    return null;
                }
                HttpEntity httpEntity = response.getEntity();
                if (httpEntity != null) {
                    String responseEntityString = EntityUtils.toString(httpEntity);
                    final int statusCode = response.getCode();
                    if (HttpStatus.SC_OK == statusCode) {
                        JSONObject responseEntityJson = new JSONObject(responseEntityString);
                        String accessToken = responseEntityJson.getString("access_token");
                        String refreshToken = responseEntityJson.getString("refresh_token");
                        // Decode the access token payload (middle JWT segment) to read userId.
                        // The token is not verified here – trust is established by HTTPS and
                        // the prior Keycloak authentication exchange.
                        try {
                            String[] jwtParts = accessToken.split("\\.");
                            if (jwtParts.length >= 2) {
                                byte[] payloadBytes = java.util.Base64.getUrlDecoder()
                                        .decode(padBase64(jwtParts[1]));
                                JSONObject payload = new JSONObject(new String(payloadBytes,
                                        java.nio.charset.StandardCharsets.UTF_8));
                                if (payload.has(KeycloakUtil.USER_ID_TOKEN_ATT)) {
                                    this.userId = payload.getLong(KeycloakUtil.USER_ID_TOKEN_ATT);
                                } else {
                                    LOG.warn("Keycloak token does not contain '{}' claim.",
                                            KeycloakUtil.USER_ID_TOKEN_ATT);
                                }
                                if (payload.has(KeycloakUtil.PREFERRED_USERNAME)) {
                                    this.userName = payload.getString(KeycloakUtil.PREFERRED_USERNAME);
                                } else {
                                    LOG.warn("Keycloak token does not contain '{}' claim.",
                                            KeycloakUtil.PREFERRED_USERNAME);
                                }
                            }
                        } catch (Exception e) {
                            LOG.error("Could not extract userId from access token: {}", e.getMessage());
                        }
                        refreshToken(keycloakURL, refreshToken);
                        return accessToken;
                    }
                }
            } catch (Exception e) {
                LOG.error(e.getMessage());
            }
        } catch (UnsupportedEncodingException e) {
            LOG.error(e.getMessage());
        }
        return null;
    }

    private static String padBase64(String base64Url) {
        int remainder = base64Url.length() % 4;
        if (remainder == 0)
            return base64Url;
        return base64Url + "=".repeat(4 - remainder);
    }

    /**
     * Start job, that refreshes the access token every 240 seconds.
     * The default access token lifetime of Keycloak is 5 min (300 secs),
     * we update after 4 min (240 secs) to use the time frame, but not to
     * be to close to the end.
     */
    private void refreshToken(String keycloakURL, String refreshToken) {
        final StringBuilder postBody = new StringBuilder();
        postBody.append("client_id=shanoir-uploader");
        postBody.append("&grant_type=refresh_token");
        postBody.append("&refresh_token=").append(refreshToken);
        ScheduledExecutorService executor = Executors.newScheduledThreadPool(1);
        Runnable task = () -> {
            try {
                try (CloseableHttpResponse response = httpService.post(keycloakURL, postBody.toString(), true)) {
                    String responseEntityString = EntityUtils.toString(response.getEntity());
                    final int statusCode = response.getCode();
                    if (HttpStatus.SC_OK == statusCode) {
                        JSONObject responseEntityJson = new JSONObject(responseEntityString);
                        String newAccessToken = responseEntityJson.getString("access_token");
                        if (newAccessToken != null) {
                            this.setAccessToken(newAccessToken);
                        } else {
                            LOG.error("ERROR: with access token refresh.");
                        }
                        LOG.debug("Access token has been refreshed for user: " + userId);
                    } else {
                        LOG.error("ERROR: Access token could NOT be refreshed: HttpStatus-" + statusCode);
                    }
                }
            } catch (Exception e) {
                LOG.error(e.getMessage(), e);
            }
        };
        executor.scheduleAtFixedRate(task, 0, 240, TimeUnit.SECONDS);
    }

    public List<Study> findStudies() throws Exception {
        long startTime = System.currentTimeMillis();
        try (CloseableHttpResponse response = httpService.get(this.serviceURLStudiesFind)) {
            long stopTime = System.currentTimeMillis();
            long elapsedTime = stopTime - startTime;
            LOG.debug("findStudies: " + elapsedTime + "ms");
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                List<Study> studies = Util.getMappedList(response, Study.class);
                return studies;
            } else {
                LOG.error("Could not get studies (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                return null;
            }
        }
    }

    public List<Study> findStudiesNamesAndCenters() throws Exception {
        long startTime = System.currentTimeMillis();
        try (CloseableHttpResponse response = httpService.get(this.serviceURLStudiesFindNamesAndCenters)) {
            long stopTime = System.currentTimeMillis();
            long elapsedTime = stopTime - startTime;
            LOG.debug("findStudiesNamesAndCenters: " + elapsedTime + "ms");
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                List<Study> studies = Util.getMappedList(response, Study.class);
                return studies;
            } else {
                LOG.error("Could not get study names and centers (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                return null;
            }
        }
    }

    public List<Study> findStudiesPublicData() throws Exception {
        long startTime = System.currentTimeMillis();
        try (CloseableHttpResponse response = httpService.get(this.serviceURLStudiesFindPublicData)) {
            long stopTime = System.currentTimeMillis();
            long elapsedTime = stopTime - startTime;
            LOG.debug("findStudiesPublicData: " + elapsedTime + "ms");
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                List<Study> studies = Util.getMappedList(response, Study.class);
                return studies;
            } else {
                if (code != HttpStatus.SC_NO_CONTENT) {
                    LOG.error("Could not get study public data (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
                return null;
            }
        }
    }

    public StudyUser addStudyUser(
            final Long studyId,
            final StudyUser studyUser) {
        try {
            String json = Util.objectWriter.writeValueAsString(studyUser);
            try (CloseableHttpResponse response = httpService.post(
                    this.serviceURLStudyUser + studyId, json, false)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    return Util.getMappedObject(response, StudyUser.class);
                } else if (code == HttpStatus.SC_UNPROCESSABLE_ENTITY) {
                    return studyUser;
                } else {
                    LOG.error("Error in addStudyUser: studyId={}, userId={} (status code: {}, message: {})",
                            studyId, studyUser.getUserId(), code,
                            apiResponseMessages.getOrDefault(code, "unknown status code"));
                }
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        } catch (Exception e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    public boolean removeStudyUser(final Long studyId, final Long userId) {
        try {
            try (CloseableHttpResponse response = httpService.delete(
                    this.serviceURLStudyUser + studyId + "/" + userId)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_NO_CONTENT || code == HttpStatus.SC_OK) {
                    return true;
                } else {
                    LOG.error("Error in removeStudyUser: studyId={}, userId={} (status code: {}, message: {})",
                            studyId, userId, code,
                            apiResponseMessages.getOrDefault(code, "unknown status code"));
                }
            }
        } catch (Exception e) {
            LOG.error(e.getMessage(), e);
        }
        return false;
    }

    public List<Subject> findSubjects() throws Exception {
        long startTime = System.currentTimeMillis();
        try (CloseableHttpResponse response = httpService.get(this.serviceURLSubjectsFind)) {
            long stopTime = System.currentTimeMillis();
            long elapsedTime = stopTime - startTime;
            LOG.debug("findSubjects: " + elapsedTime + "ms");
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                List<Subject> subjects = Util.getMappedPageContent(response, Subject.class);
                return subjects;
            } else {
                LOG.error("Could not get subjects (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                return null;
            }
        }
    }

    public List<StudyCard> findStudyCardsByStudyIds(IdList studyIds) throws Exception {
        try {
            String json = Util.objectWriter.writeValueAsString(studyIds);
            long startTime = System.currentTimeMillis();
            try (CloseableHttpResponse response = httpService.post(this.serviceURLStudyCardsByStudyIds, json, false)) {
                long stopTime = System.currentTimeMillis();
                long elapsedTime = stopTime - startTime;
                LOG.info("findStudyCardsByStudyIds: " + elapsedTime + "ms");
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    List<StudyCard> studyCards = Util.getMappedList(response, StudyCard.class);
                    return studyCards;
                } else {
                    LOG.error("Could not get study cards for studyIds (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    public List<StudyCard> findStudyCards() throws Exception {
        try {
            long startTime = System.currentTimeMillis();
            try (CloseableHttpResponse response = httpService.get(this.serviceURLStudyCardsFind)) {
                long stopTime = System.currentTimeMillis();
                long elapsedTime = stopTime - startTime;
                LOG.debug("findStudyCards: " + elapsedTime + "ms");
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    List<StudyCard> studyCards = Util.getMappedList(response, StudyCard.class);
                    return studyCards;
                } else {
                    LOG.error("Could not get study cards (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    public Subject findSubjectByStudyIdAndSubjectIdentifier(Long studyId, String subjectIdentifier) throws Exception {
        long startTime = System.currentTimeMillis();
        try (CloseableHttpResponse response = httpService
                .get(this.serviceURLSubjectsFindByStudyIdAndIdentifier + studyId + "/" + URLEncoder.encode(subjectIdentifier, "UTF-8"))) {
            long stopTime = System.currentTimeMillis();
            long elapsedTime = stopTime - startTime;
            LOG.info("findSubjectByStudyIdAndSubjectIdentifier: " + elapsedTime + "ms");
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                Subject subject = Util.getMappedObject(response, Subject.class);
                return subject;
            } else if (code == HttpStatus.SC_NO_CONTENT) {
                return null; // no content, not found is fine as well
            } else {
                LOG.warn("Could not find subject with study id and identifier (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                throw new Exception(code + " Error with findSubjectByStudyIdAndSubjectIdentifier search");
            }
        }
    }

    public List<Subject> findSubjectsByStudy(Long studyId) throws Exception {
        long startTime = System.currentTimeMillis();
        URIBuilder b = new URIBuilder(this.serviceURLSubjectsByStudyId + studyId + "/allSubjects");
        b.addParameter("preclinical", "null");
        URL url = b.build().toURL();
        try (CloseableHttpResponse response = httpService.get(url.toString())) {
            long stopTime = System.currentTimeMillis();
            long elapsedTime = stopTime - startTime;
            LOG.info("findSubjectsByStudy: " + elapsedTime + "ms");
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                List<Subject> subjects = Util.getMappedList(response, Subject.class);
                LOG.info("findSubjectsByStudy: " + subjects.size() + " subjects found for study: " + studyId);
                return subjects;
            } else {
                LOG.error("Could not get subjects from study id " + studyId + " (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                return null;
            }
        }
    }

    public String createTempDir() throws Exception {
        try (CloseableHttpResponse response = httpService.get(this.serviceURLImporterCreateTempDir)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                String importTempDirId = Util.getMappedObject(response, String.class);
                return importTempDirId;
            } else {
                LOG.error("Could not create tempDir on server (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                return null;
            }
        }
    }

    public List<Examination> findExaminationsBySubjectId(Long subjectId) throws Exception {
        if (subjectId != null) {
            long startTime = System.currentTimeMillis();
            try (CloseableHttpResponse response = httpService.get(this.serviceURLExaminationsBySubjectId + subjectId)) {
                long stopTime = System.currentTimeMillis();
                long elapsedTime = stopTime - startTime;
                LOG.info("findExaminationsBySubjectId: " + elapsedTime + "ms");
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    List<Examination> examinations = Util.getMappedList(response, Examination.class);
                    LOG.info("findExaminationsBySubjectId: " + examinations.size() + " examinations found for subject: "
                            + subjectId);
                    return examinations;
                } else {
                    LOG.info("Exam(s) not found for subject with Id: " + subjectId + " (status code: " + code
                            + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        }
        return null;
    }

    public List<Examination> findExaminations() throws Exception {
        long startTime = System.currentTimeMillis();
        try (CloseableHttpResponse response = httpService.get(this.serviceURLExaminationsFind)) {
            long stopTime = System.currentTimeMillis();
            long elapsedTime = stopTime - startTime;
            LOG.debug("findExaminations: " + elapsedTime + "ms");
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                List<Examination> examinations = Util.getMappedPageContent(response, Examination.class);
                LOG.debug("findExaminations: " + examinations.size() + " examinations.");
                return examinations;
            } else {
                LOG.info("Exam(s) not found (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
            }
        }
        return null;
    }

    public List<DatasetAcquisition> findAcquisitions() throws Exception {
        long startTime = System.currentTimeMillis();
        try (CloseableHttpResponse response = httpService.get(this.serviceURLAcquisitionsFind)) {
            long stopTime = System.currentTimeMillis();
            long elapsedTime = stopTime - startTime;
            LOG.debug("findAcquisitions: " + elapsedTime + "ms");
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                List<DatasetAcquisition> acquisitions = Util.getMappedPageContent(response, DatasetAcquisition.class);
                LOG.debug("findAcquisitions: " + acquisitions.size() + " acquisitions.");
                return acquisitions;
            } else {
                LOG.info("Acquisition(s) not found (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
            }
        }
        return null;
    }

    public List<Long> findDatasetIdsByStudyId(Long studyId) throws Exception {
        if (studyId != null) {
            List<Long> datasetIds = new ArrayList<Long>();
            URIBuilder b = new URIBuilder(this.serviceURLSubjectsByStudyId + studyId + "/allSubjects");
            b.addParameter("preclinical", "null");
            URL url = b.build().toURL();
            try (CloseableHttpResponse response = httpService.get(url.toString())) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    List<Subject> subjects = Util.getMappedList(response, Subject.class);
                    for (Subject subject : subjects) {
                        List<Long> ids = findDatasetIdsBySubjectIdStudyId(subject.getId(), studyId);
                        if (ids != null) {
                            datasetIds.addAll(ids);
                        }
                    }
                    return datasetIds;
                } else {
                    LOG.error("Could not get subjects ids from study id " + studyId + " (status code: " + code
                            + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        }
        return null;
    }

    public List<Long> findDatasetIdsBySubjectId(Long subjectId) throws Exception {
        if (subjectId != null) {
            try (CloseableHttpResponse response = httpService.get(this.serviceURLDatasets + "subject/" + subjectId)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    List<Long> datasetIds = Util.getMappedList(response, Long.class);
                    return datasetIds;
                } else {
                    LOG.error("Could not get dataset ids from subject id " + subjectId + " (status code: " + code
                            + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        }
        return null;
    }

    public List<Long> findDatasetIdsBySubjectIdStudyId(Long subjectId, Long studyId) throws Exception {
        if (subjectId != null) {
            try (CloseableHttpResponse response = httpService
                    .get(this.serviceURLDatasets + "subject/" + subjectId + "/study/" + studyId)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    List<Long> datasetIds = Util.getMappedList(response, Long.class);
                    return datasetIds;
                } else {
                    LOG.error("Could not get dataset ids from subject id " + subjectId + " and study id " + studyId
                            + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        }
        return null;
    }

    public List<AcquisitionEquipment> findAcquisitionEquipments() throws Exception {
        long startTime = System.currentTimeMillis();
        try (CloseableHttpResponse response = httpService.get(this.serviceURLAcquisitionEquipments)) {
            long stopTime = System.currentTimeMillis();
            long elapsedTime = stopTime - startTime;
            LOG.info("findAcquisitionEquipments: " + elapsedTime + "ms");
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                List<AcquisitionEquipment> acquisitionEquipments = Util.getMappedList(response,
                        AcquisitionEquipment.class);
                return acquisitionEquipments;
            } else {
                LOG.error("Could not find acquisition equipments (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
            }
        }
        return null;
    }

    public List<AcquisitionEquipment> findAcquisitionEquipmentsBySerialNumber(String serialNumber) throws Exception {
        long startTime = System.currentTimeMillis();
        try (CloseableHttpResponse response = httpService
                .get(this.serviceURLAcquisitionEquipmentsBySerialNumber + serialNumber)) {
            long stopTime = System.currentTimeMillis();
            long elapsedTime = stopTime - startTime;
            LOG.info("findAcquisitionEquipmentsBySerialNumber: " + elapsedTime + "ms");
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                List<AcquisitionEquipment> acquisitionEquipments = Util.getMappedList(response,
                        AcquisitionEquipment.class);
                return acquisitionEquipments;
            } else {
                LOG.error("Could not find acquisition equipments by serial number (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
            }
        }
        return null;
    }

    public List<AcquisitionEquipment> findAcquisitionEquipmentsOrCreateByEquipmentDicom(
            final EquipmentDicom equipmentDicom, Long centerId) {
        try {
            long startTime = System.currentTimeMillis();
            String json = Util.objectWriter.writeValueAsString(equipmentDicom);
            try (CloseableHttpResponse response = httpService
                    .post(this.serviceURLAcquisitionEquipmentsFindOrCreateByEquipmentDicom + centerId, json, false)) {
                long stopTime = System.currentTimeMillis();
                long elapsedTime = stopTime - startTime;
                LOG.info("findAcquisitionEquipmentsOrCreateByEquipmentDicom: " + elapsedTime + "ms");
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    List<AcquisitionEquipment> acquisitionEquipments = Util.getMappedList(response,
                            AcquisitionEquipment.class);
                    return acquisitionEquipments;
                } else {
                    LOG.error("Could not find acquisition equipment(s) or create by equipment dicom (status code: "
                            + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            } catch (Exception e) {
                LOG.error(e.getMessage(), e);
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    public void uploadFile(String tempDirId, File file) throws Exception {
        try (CloseableHttpResponse response = httpService.postFile(this.serviceURLImporterCreateTempDir, tempDirId,
                file)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
            } else {
                LOG.error("Error in uploadFile: with tempDirId " + tempDirId + " with file (path: "
                        + file.getAbsolutePath() + ", size in bytes: " + Files.size(file.toPath()) + "), status code: "
                        + code + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code"));
                throw new Exception("Error in uploadFile.");
            }
        }
    }

    /**
     * New upload variant used by newer ShanoirUploader versions: uploads the file directly into a
     * seriesInstanceUID sub-folder on the server.
     */
    public void uploadFile(String tempDirId, String seriesInstanceUID, File file) throws Exception {
        String url = this.serviceURLImporterCreateTempDir + "/" + tempDirId + "/series/" + seriesInstanceUID;
        try (CloseableHttpResponse response = httpService.postFile(url, file)) {
            int code = response.getCode();
            if (code != HttpStatus.SC_OK) {
                LOG.error("Error in uploadFile (series): tempDirId={}, seriesInstanceUID={}, file (path: {}, size in bytes: {}), status code: {}, message: {}",
                        tempDirId, seriesInstanceUID, file.getAbsolutePath(), Files.size(file.toPath()), code,
                        apiResponseMessages.getOrDefault(code, "unknown status code"));
                throw new Exception("Error in uploadFile (series).");
            }
        }
    }

    public ImportJobBase uploadDicom(File file) throws Exception {
        try (CloseableHttpResponse response = httpService.postFile(this.serviceURLImporterUploadDicom, file)) {
            try (response) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    ImportJobBase importJob = Util.getMappedObject(response, ImportJobBase.class);
                    return importJob;
                } else {
                    LOG.error("Error in uploadDicom: "
                            + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                    throw new Exception("Error in uploadDicom");
                }
            }
        }
    }

    /**
     * Calls the "upload multiple examinations" endpoint: a single subject
     * folder containing several exam sub-folders, each zipped and imported
     * (subject/examination creation and import job start) directly server-side.
     * Response is parsed as {@link ImportJobBase} to stay consistent with the
     * rest of the client, even though the endpoint's declared return type is
     * the richer {@code ImportJob}.
     */
    public ImportJobBase uploadMultipleDicom(File file, Long studyId, String studyName, Long studyCardId,
            Long centerId, Long equipmentId) throws Exception {
        StringBuilder url = new StringBuilder(this.serviceURLImporterUploadMultipleDicom);
        url.append(studyId)
                .append("/studyName/").append(URLEncoder.encode(studyName, "UTF-8"))
                .append("/studyCard/").append(studyCardId)
                .append("/center/").append(centerId)
                .append("/equipment/").append(equipmentId)
                .append("/");
        try (CloseableHttpResponse response = httpService.postFile(url.toString(), file)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                return Util.getMappedObject(response, ImportJobBase.class);
            } else {
                LOG.error("Error in uploadMultipleDicom: studyId={} (status code: {}, message: {})",
                        studyId, code, apiResponseMessages.getOrDefault(code, "unknown status code"));
                throw new Exception("Error in uploadMultipleDicom");
            }
        }
    }

    /**
     * 1st EEG import step: uploads and unzips the EEG archive server-side and
     * gets back a first, mostly-empty {@link EegImportJob} (workFolder, archive
     * name, user info).
     */
    public EegImportJob uploadEEGZip(File file) throws Exception {
        try (CloseableHttpResponse response = httpService.postFile(this.serviceURLImporterUploadEeg, file)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                return Util.getMappedObject(response, EegImportJob.class);
            } else {
                LOG.error("Error in uploadEEGZip (status code: {}, message: {})",
                        code, apiResponseMessages.getOrDefault(code, "unknown status code"));
                throw new Exception("Error in uploadEEGZip");
            }
        }
    }

    /**
     * 2nd EEG import step: analyzes the uploaded .vhdr/.edf file(s) to fill in
     * channels, events and datasets on the {@link EegImportJob}.
     */
    public EegImportJob analyzeEegZipFile(EegImportJob importJob) throws Exception {
        String json = Util.objectWriter.writeValueAsString(importJob);
        try (CloseableHttpResponse response = httpService.post(this.serviceURLImporterAnalyzeEeg, json, false)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                return Util.getMappedObject(response, EegImportJob.class);
            } else {
                LOG.error("Error in analyzeEegZipFile (status code: {}, message: {})",
                        code, apiResponseMessages.getOrDefault(code, "unknown status code"));
                throw new Exception("Error in analyzeEegZipFile");
            }
        }
    }

    /**
     * 3rd EEG import step: sends the completed {@link EegImportJob} (with
     * examination/study set) to trigger the actual dataset creation.
     */
    public void startImportEEGJob(EegImportJob importJob) throws Exception {
        String json = Util.objectWriter.writeValueAsString(importJob);
        try (CloseableHttpResponse response = httpService.post(this.serviceURLImporterStartImportEegJob, json, false)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                LOG.info("EEG import job started on server for examination: {}", importJob.getExaminationId());
            } else {
                LOG.error("Error in startImportEEGJob (status code: {}, message: {})",
                        code, apiResponseMessages.getOrDefault(code, "unknown status code"));
                throw new Exception("Error in startImportEEGJob");
            }
        }
    }

    public void startImportJob(String id, String importJobJsonStr) throws Exception {
        try (CloseableHttpResponse response = httpService.post(this.serviceURLImporterStartImportJob, importJobJsonStr,
                false)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                LOG.info("ImportJob {} started on server.", id);
            } else {
                LOG.error("Error in startImportJob: with json " + importJobJsonStr + " (status code: " + code
                        + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                throw new Exception("Error in startImportJob");
            }
        }
    }

    public ImportJobStatus getImportJobStatus(String id) throws Exception {
        try (CloseableHttpResponse response = httpService.get(this.serviceURLImporterStatus + id)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                return Util.getMappedObject(response, ImportJobStatus.class);
            } else if (code == HttpStatus.SC_NOT_FOUND) {
                return null;
            } else {
                LOG.error("Could not get import job status for id " + id
                        + " (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                throw new Exception("Error in getImportJobStatus");
            }
        }
    }

    public CloseableHttpResponse downloadDatasetById(Long datasetId, String format) throws Exception {
        if (datasetId != null) {
            URIBuilder b = new URIBuilder(this.serviceURLDatasets + "download/" + datasetId);
            b.addParameter("format", format);
            URL url = b.build().toURL();
            try (CloseableHttpResponse response = httpService.get(url.toString())) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    return response;
                } else {
                    LOG.error("Could not get dataset id " + datasetId + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        }
        return null;
    }

    public CloseableHttpResponse downloadDatasetsByIds(List<Long> datasetIds, String format) throws Exception {
        if (datasetIds != null) {
            URIBuilder b = new URIBuilder(this.serviceURLDatasets + "massiveDownload");
            for (Long datasetId : datasetIds) {
                b.addParameter("datasetIds", String.valueOf(datasetId));
            }
            b.addParameter("format", format);
            URL url = b.build().toURL();
            CloseableHttpResponse response = httpService.post(url.toString(), "", false);
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                return response;
            } else {
                LOG.error("Could not get dataset ids " + datasetIds + " (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
            }
        }
        return null;
    }

    public CloseableHttpResponse downloadDatasetsByStudyId(Long studyId, String format) throws Exception {
        if (studyId != null) {
            URIBuilder b = new URIBuilder(this.serviceURLDatasets + "massiveDownloadByStudy");
            b.addParameter("studyId", Long.toString(studyId));
            b.addParameter("format", format);
            URL url = b.build().toURL();
            try (CloseableHttpResponse response = httpService.get(url.toString())) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    return response;
                } else {
                    LOG.error("Could not get dataset of study " + studyId + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        }
        return null;
    }

    public Study createStudy(final Study study) {
        try {
            String json = Util.objectWriter.writeValueAsString(study);
            try (CloseableHttpResponse response = httpService.post(this.serviceURLStudiesCreate, json, false)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    Study studyCreated = Util.getMappedObject(response, Study.class);
                    return studyCreated;
                } else {
                    LOG.error("Error in createStudy: with study " + study.getName()
                            + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        } catch (Exception ioE) {
            LOG.error(ioE.getMessage(), ioE);
        }
        return null;
    }

    public Study approveDraftStudy(final Long studyId) {
        try {
            String url = this.serviceURLStudyApprove + studyId;
            try (CloseableHttpResponse response = httpService.put(url)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    Study approvedStudy = Util.getMappedObject(response, Study.class);
                    return approvedStudy;
                } else {
                    LOG.error("Error in approveDraftStudy: studyId={} (status code: {}, message: {})",
                            studyId, code,
                            apiResponseMessages.getOrDefault(code, "unknown status code"));
                }
            }
        } catch (Exception e) {
            LOG.error("Error in approveDraftStudy: studyId={}, error: {}", studyId, e.getMessage(), e);
        }
        return null;
    }

    public StudyCard createStudyCard(final StudyCard studyCard) {
        try {
            String json = Util.objectWriter.writeValueAsString(studyCard);
            try (CloseableHttpResponse response = httpService.post(this.serviceURLStudyCardsCreate, json, false)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    StudyCard studyCardCreated = Util.getMappedObject(response, StudyCard.class);
                    return studyCardCreated;
                } else {
                    LOG.error("Error in createStudyCard: " + studyCard.getName()
                            + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        } catch (Exception ioE) {
            LOG.error(ioE.getMessage(), ioE);
        }
        return null;
    }

    public Center createCenter(final Center center) {
        try {
            String json = Util.objectWriter.writeValueAsString(center);
            try (CloseableHttpResponse response = httpService.post(this.serviceURLCentersCreate, json, false)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    Center centerCreated = Util.getMappedObject(response, Center.class);
                    return centerCreated;
                } else {
                    LOG.error("Error in createCenter: with center " + center.getName() + " (status code: " + code
                            + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            } catch (Exception e) {
                LOG.error(e.getMessage(), e);
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    public Center findCenterOrCreateByInstitutionDicom(final InstitutionDicom institutionDicom, Long studyId) {
        try {
            String json = Util.objectWriter.writeValueAsString(institutionDicom);
            try (CloseableHttpResponse response = httpService
                    .post(this.serviceURLCentersFindOrCreateByInstitutionDicom + "/" + studyId, json, false)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    Center center = Util.getMappedObject(response, Center.class);
                    return center;
                } else {
                    LOG.error("Error in findCenterOrCreateByInstitutionDicom: with institution dicom "
                            + institutionDicom.getInstitutionName()
                            + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            } catch (Exception e) {
                LOG.error(e.getMessage(), e);
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    public AcquisitionEquipment createEquipment(final AcquisitionEquipment equipment) {
        try {
            String json = Util.objectWriter.writeValueAsString(equipment);
            try (CloseableHttpResponse response = httpService.post(this.serviceURLAcquisitionEquipments, json, false)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    AcquisitionEquipment equipmentCreated = Util.getMappedObject(response, AcquisitionEquipment.class);
                    return equipmentCreated;
                } else {
                    LOG.error("Error in createEquipment: with equipment " + equipment.getSerialNumber()
                            + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        } catch (Exception ioE) {
            LOG.error(ioE.getMessage(), ioE);
        }
        return null;
    }

    public List<Manufacturer> findManufacturers() {
        try (CloseableHttpResponse response = httpService.get(this.serviceURLManufacturers)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                List<Manufacturer> manufacturers = Util.getMappedList(response, Manufacturer.class);
                return manufacturers;
            } else {
                LOG.error("Could not find manufacturers (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
            }
        } catch (Exception e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    public Manufacturer createManufacturer(final Manufacturer manufacturer) {
        try {
            String json = Util.objectWriter.writeValueAsString(manufacturer);
            try (CloseableHttpResponse response = httpService.post(this.serviceURLManufacturers, json, false)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    Manufacturer manufacturerCreated = Util.getMappedObject(response, Manufacturer.class);
                    return manufacturerCreated;
                } else {
                    LOG.error("Error in createManufacturer: with manufacturer " + manufacturer.getName()
                            + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            } catch (Exception e) {
                LOG.error(e.getMessage(), e);
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    public ManufacturerModel createManufacturerModel(final ManufacturerModel manufacturerModel) {
        try {
            String json = Util.objectWriter.writeValueAsString(manufacturerModel);
            try (CloseableHttpResponse response = httpService.post(this.serviceURLManufacturerModels, json, false)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    ManufacturerModel manufacturerModelCreated = Util.getMappedObject(response,
                            ManufacturerModel.class);
                    return manufacturerModelCreated;
                } else {
                    LOG.error("Error in createManufacturerModel: with manufacturerModel " + manufacturerModel.getName()
                            + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            } catch (Exception e) {
                LOG.error(e.getMessage(), e);
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    /**
     * This method creates a subject on the server.
     *
     * @param studyId
     * @param studyCardId
     * @param modeSubjectCommonName
     * @param subject
     * @return boolean true, if success
     */
    /**
     * Message of the server for the last subject creation refused in this thread, e.g. a subject name not
     * matching the study's subject name pattern, null otherwise. Per thread: the GUI import and the mass
     * import from a table can run at the same time.
     */
    private final ThreadLocal<String> subjectCreationError = new ThreadLocal<>();

    /**
     * @return the message of the server explaining why the last call to createSubject in this thread
     *         returned null, or null when it gave none
     */
    public String getSubjectCreationError() {
        return subjectCreationError.get();
    }

    public Subject createSubject(
            final Subject subject,
            final boolean modeSubjectCommonNameManual,
            final Long centerId) {
        return createSubject(subject, modeSubjectCommonNameManual, centerId, true);
    }

    /**
     * Same as {@link #createSubject(Subject, boolean, Long)}, with checkNamePattern false to skip
     * the study's subject name pattern check on the server, for names not chosen by the user.
     */
    public Subject createSubject(
            final Subject subject,
            final boolean modeSubjectCommonNameManual,
            final Long centerId,
            final boolean checkNamePattern) {
        subjectCreationError.remove();
        try {
            String json = Util.objectWriter.writeValueAsString(subject);
            CloseableHttpResponse response;
            if (modeSubjectCommonNameManual) {
                String url = checkNamePattern ? this.serviceURLSubjectsCreate
                        : this.serviceURLSubjectsCreate + "?checkNamePattern=false";
                response = httpService.post(url, json, false);
            } else {
                response = httpService.post(this.serviceURLSubjectsCreate + "?centerId=" + centerId, json, false);
            }
            try (response) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    Subject subjectDTOCreated = Util.getMappedObject(response, Subject.class);
                    return subjectDTOCreated;
                } else {
                    String serverMessage = readErrorMessage(response);
                    subjectCreationError.set(serverMessage);
                    LOG.error("Error in createSubject: with subject " + subject.getName()
                            + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code")
                            + (serverMessage != null ? ", server message: " + serverMessage : "") + ")");
                }
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        } catch (Exception ioE) {
            LOG.error(ioE.getMessage(), ioE);
        }
        return null;
    }

    /**
     * @return the "message" of an error returned by a microservice (ErrorModel), or null
     */
    private static String readErrorMessage(CloseableHttpResponse response) {
        try {
            if (response.getEntity() == null) {
                return null;
            }
            String message = Util.mapper.readTree(EntityUtils.toString(response.getEntity())).path("message").asText(null);
            return message == null || message.isBlank() ? null : message;
        } catch (Exception e) {
            return null; // not an ErrorModel
        }
    }

    public String findValueByKey(String key) throws Exception {
        try (CloseableHttpResponse response = httpService.get(this.serviceURLKeysFindValue + key)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                return EntityUtils.toString(response.getEntity());
            } else {
                LOG.error("Could not get value from server (status code: " + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                return null;
            }
        }
    }

    /**
     * This method creates an examination on the server.
     *
     * @param examinationDTO
     * @return
     */
    public Examination createExamination(final Examination examinationDTO) {
        try {
            String json = Util.objectWriter.writeValueAsString(examinationDTO);
            try (CloseableHttpResponse response = httpService.post(this.serviceURLExaminationsCreate, json, false)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    Examination examinationDTOCreated = Util.getMappedObject(response, Examination.class);
                    return examinationDTOCreated;
                } else {
                    LOG.error("Error in createExamination: with examinationDTO " + examinationDTO.getComment()
                            + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        } catch (Exception ioE) {
            LOG.error(ioE.getMessage(), ioE);
        }
        return null;
    }

    public void deleteExamination(Long examinationUID) throws Exception {
        try (CloseableHttpResponse response = httpService.delete(this.serviceURLExaminationsDelete + examinationUID)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_NO_CONTENT) {
                LOG.info("Examination with UID " + examinationUID + " successfully deleted on server.");
            } else {
                LOG.error("Error in deleteExamination: with examinationUID " + examinationUID + " (status code: " + code
                        + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                throw new Exception("Error in deleteExamination");
            }
        }
    }


    public List<StudyCardOnStudyResultDTO> applyStudyCardOnStudy(Long studyCardId) throws Exception {
        LOG.info("Apply studycard on study, started on server.");
        try (CloseableHttpResponse response = httpService.get(this.serviceURLStudyCardsApplyOnStudy + studyCardId)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                List<StudyCardOnStudyResultDTO> results = Util.getMappedList(response, StudyCardOnStudyResultDTO.class);
                return results;
            } else {
                LOG.error("Error in applyStudyCardOnStudy: (status code: " + code
                        + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                throw new Exception("Error in applyStudyCardOnStudy");
            }
        }
    }
    
    public QualityCard createQualityCard(final QualityCard qualityCard) {
        try {
            String json = Util.objectWriter.writeValueAsString(qualityCard);
            try (CloseableHttpResponse response = httpService.post(this.serviceURLQualityCardsCreate, json, false)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    return Util.getMappedObject(response, QualityCard.class);
                } else {
                    LOG.error("Error in createQualityCard: with quality card " + qualityCard.getName()
                            + " (status code: " + code + ", message: "
                            + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        } catch (JsonProcessingException e) {
            LOG.error(e.getMessage(), e);
        } catch (Exception ioE) {
            LOG.error(ioE.getMessage(), ioE);
        }
        return null;
    }

    public QualityCardResult applyQualityCardOnStudy(Long qualityCardId) throws Exception {
        LOG.info("Apply quality card on study, started on server.");
        try (CloseableHttpResponse response =
                httpService.get(this.serviceURLQualityCardsApplyOnStudy + qualityCardId)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                return Util.getMappedObject(response, QualityCardResult.class);
            } else {
                LOG.error("Error in applyQualityCardOnStudy: (status code: " + code
                        + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                throw new Exception("Error in applyQualityCardOnStudy");
            }
        }
    }

    public QualityCardResult testQualityCardOnStudy(Long qualityCardId) throws Exception {
        LOG.info("Test quality card on study (dry-run), started on server.");
        try (CloseableHttpResponse response =
                httpService.get(this.serviceURLQualityCardsTestOnStudy + qualityCardId)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                return Util.getMappedObject(response, QualityCardResult.class);
            } else {
                LOG.error("Error in testQualityCardOnStudy: (status code: " + code
                        + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                throw new Exception("Error in testQualityCardOnStudy");
            }
        }
    }
    
    public List<QualityCard> findQualityCardsByStudyId(Long studyId) throws Exception {
        LOG.info("Retrieving qualitycards for the study : " + studyId);
        try {
            String studyIdentifier = URLEncoder.encode(Long.toString(studyId), "UTF-8");
            long startTime = System.currentTimeMillis();
            try (CloseableHttpResponse response = httpService
                    .get(this.serviceURLQualityCardsByStudyId + studyIdentifier)) {
                long stopTime = System.currentTimeMillis();
                long elapsedTime = stopTime - startTime;
                LOG.info("findQualityCardsByStudyId: " + elapsedTime + "ms");
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    List<QualityCard> qualityCards = Util.getMappedList(response, QualityCard.class);
                    return qualityCards;
                } 
                else if (code == HttpStatus.SC_NOT_FOUND) {
                    LOG.info("No quality cards found for studyId : " + studyIdentifier);
                } else {
                    LOG.error("Could not get quality cards for studyId : " + studyIdentifier + " (status code: " + code
                            + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    /**
     * Returns the centers of the given study that the current user has rights on.
     * The server filters by the user's per-center rights (StudyUser.centerIds): when the user
     * isn't center-restricted, every center of the study is returned.
     */
    public List<Center> findCentersByStudy(Long studyId) throws Exception {
        try {
            String studyIdentifier = URLEncoder.encode(Long.toString(studyId), "UTF-8");
            try (CloseableHttpResponse response = httpService
                    .get(this.serviceURLCentersFindByStudyId + studyIdentifier)) {
                int code = response.getCode();
                if (code == HttpStatus.SC_OK) {
                    return Util.getMappedList(response, Center.class);
                } else if (code == HttpStatus.SC_NO_CONTENT) {
                    return new ArrayList<>();
                } else {
                    LOG.error("Could not get accessible centers for studyId : " + studyIdentifier + " (status code: "
                            + code + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code") + ")");
                }
            }
        } catch (JacksonException e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    public Attributes getDicomInstance(String examinationUID, String seriesInstanceUID, String sopInstanceUID)
            throws Exception {
        long startTime = System.currentTimeMillis();
        URIBuilder b = new URIBuilder(this.serviceURLDatasetsDicomWebStudies
                + "/" + examinationUID
                + "/series/" + seriesInstanceUID
                + "/instances/" + sopInstanceUID);
        URL url = b.build().toURL();
        try (CloseableHttpResponse response = httpService.getDicom(url.toString())) {
            long stopTime = System.currentTimeMillis();
            long elapsedTime = stopTime - startTime;
            LOG.debug("getDicomInstance: " + elapsedTime + "ms");
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                HttpEntity entity = response.getEntity();
                if (entity != null) {
                    String contentType = entity.getContentType();
                    byte[] rawData = EntityUtils.toByteArray(entity);
                    ByteArrayDataSource ds = new ByteArrayDataSource(rawData, contentType);
                    MimeMultipart multipart = new MimeMultipart(ds);
                    if (multipart.getCount() > 0) {
                        MimeBodyPart part = (MimeBodyPart) multipart.getBodyPart(0); // assuming single-part for now
                        try (DicomInputStream din = new DicomInputStream(part.getInputStream())) {
                            return din.readDataset();
                        }
                    } else {
                        throw new RuntimeException("No parts found in multipart DICOM response.");
                    }
                }
            } else {
                LOG.error("Error in getDicomInstance: status code: "
                        + code + ", message: "
                        + apiResponseMessages.getOrDefault(code, "unknown status code"));
                throw new Exception("Error in getDicomFile");
            }
        }
        return null;
    }

    public void postDicom(File file) throws Exception {
        try (CloseableHttpResponse response = httpService
                .postFileMultipartRelated(this.serviceURLDatasetsDicomWebStudies, file)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
            } else {
                LOG.error("Error in postDicom: with file (path: "
                        + file.getAbsolutePath() + ", size in bytes: " + Files.size(file.toPath()) + "), status code: "
                        + code + ", message: " + apiResponseMessages.getOrDefault(code, "unknown status code"));
                throw new Exception("Error in postDicom");
            }
        }
    }

    /**
     * Imports a BIDS-formatted subject folder (zipped). This hits
     * the import microservice (org.shanoir.ng.importer.bids.BidsImporterApi).
     *
     */
    public ImportJobBase importBIDSDataset(File file, Long studyId, String studyName, Long centerId) throws Exception {
        StringBuilder url = new StringBuilder(this.serviceURLImporterBids);
        url.append(studyId)
                .append("/").append(URLEncoder.encode(studyName, "UTF-8"))
                .append("/").append(centerId);
        try (CloseableHttpResponse response = httpService.postFile(url.toString(), file)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                return Util.getMappedObject(response, ImportJobBase.class);
            } else {
                LOG.error("Error in importBIDSDataset: studyId={} (status code: {}, message: {})",
                        studyId, code, apiResponseMessages.getOrDefault(code, "unknown status code"));
                throw new Exception("Error in importBIDSDataset");
            }
        }
    }
    
    public DatasetsImportStatus findImportStatusByExaminationId(Long examinationId) throws Exception {
        try (CloseableHttpResponse response = httpService.get(this.serviceURLDatasetsImportStatus + examinationId)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                return Util.getMappedObject(response, DatasetsImportStatus.class);
            } else if (code == HttpStatus.SC_NOT_FOUND) {
                return null; // not started/known yet on server side
            } else {
                LOG.error("Could not get dataset import status for examinationId " + examinationId
                        + " (status code: " + code + ")");
                throw new Exception("Error in findImportStatusByExaminationId");
            }
        }
    }

    public List<DatasetLight> findDatasetsByExaminationId(Long examinationId) throws Exception {
        try (CloseableHttpResponse response = httpService.get(this.serviceURLDatasetsFindByExamination + examinationId)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                return Util.getMappedList(response, DatasetLight.class);
            } else if (code == HttpStatus.SC_NO_CONTENT) {
                return List.of();
            } else {
                LOG.error("Could not get datasets for examinationId " + examinationId
                        + " (status code: " + code + ")");
                throw new Exception("Error in findDatasetsByExaminationId");
            }
        }
    }

    /**
     * Lightweight "ping" of one DICOM instance on the server: fetches only its
     * DICOMWeb metadata (application/dicom+json, no PixelData), to check fast
     * that the instance actually made it through the import pipeline. Much
     * cheaper than {@link #getDicomInstance}, used by
     * DicomInstanceConsistencyChecker for the full pixel-by-pixel comparison.
     */
    public boolean checkDicomInstanceMetadata(String examinationUID, String seriesInstanceUID, String sopInstanceUID)
            throws Exception {
        URIBuilder b = new URIBuilder(this.serviceURLDatasetsDicomWebStudies
                + "/" + examinationUID
                + "/series/" + seriesInstanceUID
                + "/instances/" + sopInstanceUID
                + "/metadata");
        URL url = b.build().toURL();
        try (CloseableHttpResponse response = httpService.get(url.toString())) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                return true;
            } else if (code == HttpStatus.SC_NOT_FOUND) {
                return false;
            } else {
                LOG.error("Error in checkDicomInstanceMetadata: examinationUID={}, seriesInstanceUID={}, "
                        + "sopInstanceUID={} (status code: {}, message: {})",
                        examinationUID, seriesInstanceUID, sopInstanceUID, code,
                        apiResponseMessages.getOrDefault(code, "unknown status code"));
                return false;
            }
        }
    }

    public boolean checkSeriesInstanceCounts(String examinationUID, Map<String, Integer> localCountsBySeriesInstanceUID)
            throws Exception {
        String json = Util.objectWriter.writeValueAsString(localCountsBySeriesInstanceUID);
        try (CloseableHttpResponse response = httpService.post(
                this.serviceURLDatasetsDicomWebStudies + "/" + examinationUID + "/series/instanceCount/check", json, false)) {
            int code = response.getCode();
            if (code == HttpStatus.SC_OK) {
                String body = EntityUtils.toString(response.getEntity());
                return new org.json.JSONObject(body).getBoolean("consistent");
            }
            LOG.error("Error in checkSeriesInstanceCounts: examinationUID={} (status code: {})", examinationUID, code);
            throw new Exception("Error in checkSeriesInstanceCounts");
        }
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getUserName() {
        return userName;
    }

    public void setUserName(String userName) {
        this.userName = userName;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

    public String getServerURL() {
        return serverURL;
    }

    public void setServerURL(String serverURL) {
        this.serverURL = serverURL;
    }

}
