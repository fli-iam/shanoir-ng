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
import { Injectable } from '@angular/core';

import { Center } from '../../centers/shared/center.model';
import { Id } from '../../shared/models/id.model';
import { StudyCardDTOServiceAbstract } from '../../study-cards/shared/study-card.dto.abstract';
import { StudyCardDTO } from '../../study-cards/shared/study-card.dto.model';
import { StudyCard } from '../../study-cards/shared/study-card.model';
import { Subject } from '../../subjects/shared/subject.model';
import { Tag } from '../../tags/tag.model';
import { Profile } from '../../shared/models/profile.model';
import { DatasetExpressionFormat } from "../../enum/dataset-expression-format.enum";
import { SubjectDTO } from "../../subjects/shared/subject.dto";

import { SubjectNameConfig } from './subject-name-config.model';
import { StudyCenter, StudyCenterDTO } from './study-center.model';
import { StudyType } from './study-type.enum';
import { StudyUser, StudyUserDTO } from './study-user.model';
import { Study } from './study.model';

@Injectable()
export class StudyDTOService {

    /**
     * Convert from DTO to Entity
     * Warning : DO NOT USE THIS IN A LOOP, use toEntityList instead
     * @param result can be used to get an immediate temporary result without waiting async data
     */
    public toEntity(dto: StudyDTO, result?: Study): Promise<Study> {
        if (!result) result = new Study();
        StudyDTOService.mapSyncFields(dto, result);
        return Promise.resolve(result);
    }

    /**
     * Convert from a DTO list to an Entity list
     * @param result can be used to get an immediate temporary result without waiting async data
     */
    public toEntityList(dtos: StudyDTO[], result?: Study[]): Promise<Study[]>{
        if (!result) result = [];
        if (dtos) {
            for (const dto of dtos) {
                const entity = new Study();
                StudyDTOService.mapSyncFields(dto, entity);
                result.push(entity);
            }
        }
        return Promise.resolve(result);
    }

    public toSubjectList(dtos: SubjectDTO[], result: Subject[]): Promise<Subject[]> {
        if (!result) result = [];
        if (dtos) {
            for (const dto of dtos) {
                const entity = new Subject();
                entity.id = dto.id;
                entity.name = dto.name;
                entity.identifier = dto.identifier;
                entity.birthDate = dto.birthDate ? new Date(dto.birthDate) : null;
                result.push(entity);
            }
        }
        return Promise.resolve(result);
    }

    static mapSyncFields(dto: StudyDTO, entity: Study): Study {
        entity.clinical = dto.clinical;
        entity.downloadableByDefault = dto.downloadableByDefault;
        entity.endDate = dto.endDate ? new Date(dto.endDate) : null;
        //entity.experimentalGroupsOfSubjects = dto.experimentalGroupsOfSubjects;
        entity.id = dto.id;
        entity.challenge = dto.challenge;
        entity.name = dto.name;
        entity.nbExaminations = dto.nbExaminations;
        entity.nbSubjects = dto.nbSubjects;
        entity.protocolFilePaths = dto.protocolFilePaths;
        entity.profile = dto.profile;
        entity.description = dto.description;
        entity.license = dto.license;
        entity.dataUserAgreementPaths = dto.dataUserAgreementPaths;
        entity.startDate = dto.startDate ? new Date(dto.startDate) : null;
        if (dto.studyCenterList) {
            entity.studyCenterList = (dto.studyCenterList as StudyCenterDTO[]).map(dtoStudyCenter => {
                const studyCenter: StudyCenter = this.dtoToStudyCenter(dtoStudyCenter);
                studyCenter.study = entity;
                return studyCenter;
            });
        } else {
            entity.studyCenterList = [];
        }
        entity.studyStatus = dto.studyStatus;
        entity.studyType = dto.studyType;
        if (dto.subjects) {
            entity.subjects = dto.subjects.map(subjectDto => this.dtoToSubject(subjectDto));
        } else {
            entity.subjects = [];
        }
        if (dto.studyUserList) {
            entity.studyUserList = dto.studyUserList.map(studyUserDto => {
                const studyUser: StudyUser = new StudyUser();
                studyUser.confirmed = studyUserDto.confirmed;
                studyUser.expirationDate = studyUserDto.expirationDate ? new Date(studyUserDto.expirationDate) : null;
                studyUser.id = studyUserDto.id;
                studyUser.receiveNewImportReport = studyUserDto.receiveNewImportReport;
                studyUser.receiveStudyUserReport = studyUserDto.receiveStudyUserReport;
                studyUser.study = entity;
                studyUser.studyUserRights = studyUserDto.studyUserRights;
                studyUser.user = studyUserDto.user;
                studyUser.userId = studyUserDto.userId;
                studyUser.userName = studyUserDto.userName;
                studyUser.centers = studyUserDto.centerIds?.map(centerId => {
                    const center: Center = new Center();
                    center.id = centerId;
                    return center;
                });
                return studyUser;
            });
        } else {
            entity.studyUserList = [];
        }
        //entity.timepoints = dto.timepoints;
        entity.visibleByDefault = dto.visibleByDefault;
        entity.withExamination = dto.withExamination;
        entity.studyCardPolicy = dto.studyCardPolicy;
        if (dto.studyUserList) {
            entity.nbMembers = dto.studyUserList.length;
        }
        if (dto.studyCards) {
            entity.studyCardList = dto.studyCards.map(studyCardDTO => StudyCardDTOServiceAbstract.mapSyncFields(studyCardDTO, new StudyCard()));
        } else {
            entity.studyCardList = [];
        }
        if (dto.tags) {
            entity.tags = dto.tags.map(this.tagDTOToTag);
        } else {
            entity.tags = [];
        }

        if (dto.studyTags) {
            entity.studyTags = dto.studyTags.map(this.tagDTOToTag);
        } else {
            entity.studyTags = [];
        }

        if(dto.storageVolume){
            entity.totalSize = dto.storageVolume.total;
            entity.detailedSizes = this.studyStorageVolumeDTOToDetailedSizes(dto.storageVolume)
        }

        entity.isDraft = dto.isDraft;
        entity.neurobagelExport = dto.neurobagelExport;
        if (dto.extraDetails) {
            entity.expectedNbOfSubjects = dto.extraDetails.expectedNbOfSubjects;
            entity.averageExaminationSize = dto.extraDetails.averageExaminationSize;
            entity.estimatedTotalVolume = dto.extraDetails.estimatedTotalVolume;
            entity.expectedNbOfCenters = dto.extraDetails.expectedNbOfCenters;
            entity.inclusionRate = dto.extraDetails.inclusionRate;
            entity.inclusionRateUnit = dto.extraDetails.inclusionRateUnit;
            entity.sponsor = dto.extraDetails.sponsor;
            entity.principalInvestigator = dto.extraDetails.principalInvestigator;
            entity.scientificAdvisor = dto.extraDetails.scientificAdvisor;
            entity.subjectNameConfig = dto.extraDetails.subjectNameConfig;
            entity.subjectNamePattern = dto.extraDetails.subjectNamePattern;
        }

        return entity;
    }

    static studyStorageVolumeDTOToDetailedSizes(dto: StudyStorageVolumeDTO): Map<string, number> {
        const datasetSizes = dto;
        const sizesByLabel = new Map<string, number>()

        for(const sizeByFormat of datasetSizes.volumeByFormat){
            if(sizeByFormat.size > 0){
                sizesByLabel.set(DatasetExpressionFormat.getLabel(sizeByFormat.format), sizeByFormat.size);
            }
        }

        if(datasetSizes.extraDataSize > 0){
            sizesByLabel.set("Other files (DUA, protocol...)", datasetSizes.extraDataSize);
        }

        return sizesByLabel;
    }

    static tagDTOToTag(tagDTO: any): Tag {
        const tag: Tag = new Tag();
        tag.id = tagDTO.id;
        tag.name = tagDTO.name;
        tag.color = tagDTO.color;
        return tag;
    }

    static dtoToSubject(dtoSubject: SubjectDTO): Subject {
        const subject: Subject = new Subject();
        subject.name = dtoSubject.name;
        subject.imagedObjectCategory = dtoSubject.imagedObjectCategory;
        subject.birthDate = dtoSubject.birthDate;
        subject.id = dtoSubject.id;
        subject.subjectType = dtoSubject.subjectType;
        subject.physicallyInvolved = dtoSubject.physicallyInvolved;
        subject.isAlreadyAnonymized = dtoSubject.isAlreadyAnonymized;
        subject.studyIdentifier = dtoSubject.studyIdentifier;
        subject.tags = dtoSubject.tags?.map(tagDTO => this.tagDTOToTag(tagDTO));
        subject.qualityTag = dtoSubject.qualityTag;
        subject.studyId = dtoSubject.studyId;
        subject.languageHemisphericDominance = dtoSubject.languageHemisphericDominance;
        subject.manualHemisphericDominance = dtoSubject.manualHemisphericDominance;
        subject.identifier = dtoSubject.identifier;
        subject.preclinical = dtoSubject.preclinical;
        subject.sex = dtoSubject.sex;
        subject.selected = dtoSubject.selected;

        return subject;
    }

    static dtoToStudyCenter(dtoStudyCenter: StudyCenterDTO): StudyCenter {
        const studyCenter: StudyCenter = new StudyCenter();
        studyCenter.id = dtoStudyCenter.id;
        if (dtoStudyCenter.center) {
            studyCenter.center = new Center();
            studyCenter.center.id = dtoStudyCenter.center.id;
            studyCenter.center.name = dtoStudyCenter.center.name;
            studyCenter.subjectNamePrefix = dtoStudyCenter.subjectNamePrefix;
        }
        return studyCenter;
    }

    static centerStudyDTOtoStudy(dto: CenterStudyDTO): Study {
        const study: Study = new Study();
        study.id = dto.id;
        study.name = dto.name;
        study.profile = dto.profile;
        if (dto.studyCenterList) {
            study.studyCenterList = (dto.studyCenterList as StudyCenterDTO[]).map(dtoStudyCenter => {
                return this.dtoToStudyCenter(dtoStudyCenter);
            });
        } else {
            study.studyCenterList = [];
        }
        if (dto.tags) {
          study.tags = dto.tags.map(tagDTO => this.tagDTOToTag(tagDTO));
        } else {
          study.tags = [];
        }
        study.subjectNamePattern = dto.subjectNamePattern;
        study.subjectNameConfig = dto.subjectNameConfig ?? null;
        return study;
    }
}

export class StudyDTO {
    id: number;
    clinical: boolean;
    downloadableByDefault: boolean;
    endDate: Date;
    //examinationIds: number[];
    experimentalGroupsOfSubjects: Id[];
    challenge: boolean;
    name: string;
    nbExaminations: number;
    nbSubjects: number;
    nbMembers: number;
    protocolFilePaths: string[];
    dataUserAgreementPaths: string[];
    profile: Profile;
    startDate: Date;
    studyCenterList: StudyCenterDTO[];
    studyStatus: 'IN_PROGRESS' | 'FINISHED';
    studyType: StudyType;
    studyUserList: StudyUserDTO[];
    subjects: SubjectDTO[] = [];
    //timepoints: Timepoint[];
    visibleByDefault: boolean;
    withExamination: boolean;
    studyCardPolicy: string;
    tags: Tag[];
    studyTags: Tag[];
    studyCards: StudyCardDTO[];
    description: string;
    license: string;
    storageVolume: StudyStorageVolumeDTO;
    isDraft: boolean;
    neurobagelExport: boolean;
    extraDetails: StudyExtraDetailsDTO;

    constructor(study: Study) {
        this.id = study.id ? study.id : null;
        this.clinical = study.clinical;
        this.downloadableByDefault = study.downloadableByDefault;
        this.endDate = study.endDate;
        this.experimentalGroupsOfSubjects = study.experimentalGroupsOfSubjects ? study.experimentalGroupsOfSubjects.map(egos => new Id(egos.id)) : null;
        this.name = study.name;
        this.profile = study.profile;
        this.challenge = study.challenge;
        this.protocolFilePaths = study.protocolFilePaths;
        this.dataUserAgreementPaths = study.dataUserAgreementPaths;
        this.startDate = study.startDate;
        this.studyCenterList = study.studyCenterList ? study.studyCenterList.map(sc => {
            const dto = new StudyCenterDTO(sc);
            dto.study = null;
            return dto;
        }) : null;
        this.studyStatus = study.studyStatus;
        this.studyType = study.studyType;
        this.studyUserList = study.studyUserList ? study.studyUserList.map(su => {
            const dto = new StudyUserDTO(su);
            dto.study = null;
            return dto;
        }) : null;
        this.subjects = study.subjects ? study.subjects.map(su => {
            su.study = study;
            const dto = new SubjectDTO(su);
            dto.study = null;
            return dto;
        }) : null;
        this.visibleByDefault = study.visibleByDefault;
        this.studyCardPolicy = study.studyCardPolicy;
        this.withExamination = study.withExamination;
        this.tags = study.tags;
        this.studyTags = study.studyTags;
        this.description = study.description;
        this.license = study.license;
        this.isDraft = study.isDraft;
        this.neurobagelExport = study.neurobagelExport;
        this.extraDetails = {
            "expectedNbOfSubjects": study.expectedNbOfSubjects,
            "averageExaminationSize": study.averageExaminationSize,
            "estimatedTotalVolume": study.estimatedTotalVolume,
            "expectedNbOfCenters": study.expectedNbOfCenters,
            "inclusionRate": study.inclusionRate,
            "inclusionRateUnit": study.inclusionRateUnit,
            "sponsor": study.sponsor,
            "principalInvestigator": study.principalInvestigator,
            "scientificAdvisor": study.scientificAdvisor,
            "subjectNameConfig": study.subjectNameConfig
        }
    }
}

export class CenterStudyDTO {
    id: number;
    name: string;
    studyCenterList: StudyCenterDTO[];
    profile: Profile;
    tags: Tag[];
    subjectNamePattern: string;
    subjectNameConfig: SubjectNameConfig;
}

export class StudyLight {
    downloadableByDefault: boolean;
    challenge: boolean;
    endDate: Date;
    id: number;
    name: string;
    nbExaminations: number;
    nbSubjects: number;
    startDate: Date;
    studyStatus: "IN_PROGRESS" | "FINISHED";
    studyType: StudyType;
    description: string;
    license: string;
    studyTags: Tag[];
    profile: Profile;
    isDraft: boolean;
    protocolFilePaths?: string[];

    static toStudy(studyLight: StudyLight): Study {
        const study: Study = new Study();
        study.id = studyLight.id;
        study.downloadableByDefault = studyLight.downloadableByDefault;
        study.endDate = studyLight.endDate;
        study.name = studyLight.name;
        study.nbExaminations = studyLight.nbExaminations;
        study.nbSubjects = studyLight.nbSubjects;
        study.startDate = studyLight.startDate;
        study.studyStatus = studyLight.studyStatus;
        study.studyType = studyLight.studyType;
        study.description = studyLight.description;
        study.studyTags = studyLight.studyTags;
        return study;
    }
}


export class StudyStatisticsDTO {
  studyId: number;
  centerId: number;
  centerName: string;
  centerPrefix: string;
  subjectId: number;
  commonName: string;
  examinationId: number;
  examinationComment: string;
  examinationDate: string;
  datasetAcquisitionId: number;
  importDate: string;
  datasetId: number;
  datasetName: string;
  modality: string;
  quality: string;
}


export class StudyStorageVolumeDTO {
    total: number;
    volumeByFormat: VolumeByFormatDTO[];
    extraDataSize: number;
}


export class VolumeByFormatDTO {
    format: DatasetExpressionFormat;
    size: number;
}

class StudyExtraDetailsDTO {
    expectedNbOfSubjects: number;
    averageExaminationSize: number;
    estimatedTotalVolume: number;
    expectedNbOfCenters: number;
    inclusionRate: number;
    inclusionRateUnit: 'PER_DAY' | 'PER_WEEK' | 'PER_MONTH' | 'PER_YEAR';
    sponsor: string;
    principalInvestigator: string;
    scientificAdvisor: string;
    subjectNameConfig: SubjectNameConfig;
    /** read-only, built by the server */
    subjectNamePattern?: string;

    constructor(study: Study) {
        this.expectedNbOfSubjects = study.expectedNbOfSubjects;
        this.averageExaminationSize = study.averageExaminationSize;
        this.estimatedTotalVolume = study.estimatedTotalVolume;
        this.expectedNbOfCenters = study.expectedNbOfCenters;
        this.inclusionRate = study.inclusionRate;
        this.inclusionRateUnit = study.inclusionRateUnit;
        this.sponsor = study.sponsor;
        this.principalInvestigator = study.principalInvestigator;
        this.scientificAdvisor = study.scientificAdvisor;
        this.subjectNameConfig = study.subjectNameConfig;
    }
}
