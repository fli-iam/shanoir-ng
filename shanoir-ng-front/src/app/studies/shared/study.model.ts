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
import { Entity } from '../../shared/components/entity/entity.abstract';
import { IdName } from '../../shared/models/id-name.model';
import { Profile } from '../../shared/models/profile.model';
import { StudyCard } from '../../study-cards/shared/study-card.model';
import { Tag } from '../../tags/tag.model';
import { User } from '../../users/shared/user.model';
import { Field } from '../../shared/reflect/field.decorator';
import { Subject } from "../../subjects/shared/subject.model";

import { SubjectNameConfig } from './subject-name-config.model';
import { StudyCenter } from './study-center.model';
import { StudyType } from './study-type.enum';
import { StudyUser } from './study-user.model';
import { Timepoint } from './timepoint.model';

export class Study extends Entity {
    @Field() clinical: boolean;
    @Field() downloadableByDefault: boolean;
    @Field() endDate: Date;
    @Field() experimentalGroupsOfSubjects: IdName[];
    @Field() id: number;
    @Field() challenge: boolean;
    @Field() name: string;
    @Field() nbExaminations: number;
    @Field() nbSubjects: number;
    @Field() nbMembers: number;
    @Field() protocolFilePaths: string[];
    @Field() dataUserAgreementPaths: string[];
    @Field() startDate: Date;
    @Field() studyCenterList: StudyCenter[] = [];
    @Field() studyStatus: 'IN_PROGRESS' | 'FINISHED' = 'IN_PROGRESS';
    @Field() profile: Profile;
    @Field() detailedSizes: Map<string, number> = null;
    totalSize: number;
    @Field() studyType: StudyType;
    @Field() subjects: Subject[] = [];
    @Field() studyUserList: StudyUser[] = [];
    @Field() timepoints: Timepoint[];
    @Field() visibleByDefault: boolean = false;
    @Field() withExamination: boolean;
    @Field() studyCardPolicy: string = "MANDATORY";
    @Field() studyCardList: StudyCard[];
    @Field() tags: Tag[];
    @Field() studyTags: Tag[];
    @Field() description: string;
    @Field() license: string;
    @Field() isDraft: boolean = false;
    @Field() neurobagelExport: boolean = false;
    @Field() expectedNbOfSubjects: number = null;
    @Field() averageExaminationSize: number = null;
    @Field() estimatedTotalVolume: number = null;
    @Field() expectedNbOfCenters: number = null;
    @Field() inclusionRate: number = null;
    @Field() inclusionRateUnit: null | 'PER_DAY' | 'PER_WEEK' | 'PER_MONTH' | 'PER_YEAR' = null;
    @Field() sponsor: string = null;
    @Field() principalInvestigator: string = null;
    @Field() scientificAdvisor: string = null;
    @Field() subjectNameConfig: SubjectNameConfig = null;
    /** Regex built by the server from subjectNameConfig, read-only: the common name of a new subject must match it. */
    subjectNamePattern: string = null;
    accessRequestedByCurrentUser: boolean = false;
    locked: boolean = false; // current user has no access

    private completeMembers(users: User[]) {
        return Study.completeMembers(this, users);
    }

    public static completeMembers(study: Study, users: User[]) {
        if (!study.studyUserList) return;
        for (const studyUser of study.studyUserList) {
            StudyUser.completeMember(studyUser, users);
        }
    }
}

export class SimpleStudy {
    id: number;
    name: string;
    tags: Tag[];
    studyTags: Tag[];
    studyUserList: StudyUser[];

    constructor(study: Study) {
        this.id = study.id ? study.id : null;
        this.name = study.name;
        this.tags = study.tags;
        this.studyTags = study.studyTags;
        this.studyUserList = study.studyUserList;
    }
}
