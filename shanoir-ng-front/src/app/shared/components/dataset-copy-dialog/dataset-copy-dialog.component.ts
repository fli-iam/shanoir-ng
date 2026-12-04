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

import { HttpClient } from '@angular/common/http';
import { Component, inject, ChangeDetectionStrategy } from '@angular/core';
import { FormsModule } from '@angular/forms';

import { CenterService } from '@app/centers/shared/center.service';
import { CopyData, CopyDataService } from '@app/studies/shared/copy-data.service';
import { Study } from '@app/studies/shared/study.model';
import { StudyService } from '@app/studies/shared/study.service';
import { allowedCenterIndexes, centerIndexForNewSubject, SubjectNameConfig, subjectNameExamples, usesCenterIndex }
    from '@app/studies/shared/subject-name-config.model';

import { StudyRightsService } from "../../../studies/shared/study-rights.service";
import { StudyUserRight } from "../../../studies/shared/study-user-right.enum";
import { ConsoleService } from "../../console/console.service";
import { KeycloakService } from "../../keycloak/keycloak.service";
import { IdName } from '../../models/id-name.model';
import { SelectBoxComponent } from '../../select/select.component';


export type InputDataset = {
    datasetId: number,
    centerId: number,
    subjectId: number,
    studyId: number
};

@Component({
    selector: 'user-action-dialog',
    templateUrl: 'dataset-copy-dialog.component.html',
    styleUrls: ['dataset-copy-dialog.component.css'],
    changeDetection: ChangeDetectionStrategy.Eager,
    imports: [SelectBoxComponent, FormsModule]
})
export class DatasetCopyDialogComponent {

    protected studies: IdName[];
    protected inputDatasets: InputDataset[] = [];
    protected ownRef: any;
    protected selectedStudy: IdName;
    protected subjectName: string = '';
    protected statusMessage: string;
    protected hasRight: boolean = false;
    protected isDatasetInStudy: boolean = false;
    protected canCopy: boolean = true;
    protected centerIds: number[] = [];
    protected subjectIds: number[] = [];
    protected consoleService = inject(ConsoleService);
    /** Selected target study with its subject name pattern and centers, null if it has no pattern. */
    protected targetStudy: Study = null;
    /** Names the copied subject could have in the target study, with its prefixes and center index. */
    protected targetNameExamples: string[] = [];
    /** A name can be generated for the copied subject: the center index to use, if any, is known. */
    protected nameCanBeGenerated: boolean = true;
    /** The target study's names contain a center index, and none of the centers the user has rights on has one. */
    protected noAllowedCenterIndex: boolean = false;
    private studiesById: Promise<Map<number, Study>>;
    private centerService = inject(CenterService);

    constructor(private http: HttpClient,
        private studyRightsService: StudyRightsService,
        private studyService: StudyService,
        private keycloakService: KeycloakService,
        private copyDataService: CopyDataService) {
    }

    public setUp(inputDatasets: InputDataset[], modalRef: any) {
        this.fetchStudies().then(() => {
            this.sortStudies();
            this.checkImportRightsOnDatasets();
        });

        this.ownRef = modalRef;
        this.inputDatasets = inputDatasets;
    }

    private fetchStudies(): Promise<void> {
        return this.studyService.findStudyIdNamesCanImport().then(studies => {
            this.studies = studies;
        });
    }

    private sortStudies() {
        this.studies.sort((a: any, b: any) => { return a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }) });
        const ids: number[] = [];
        for (const line of this.inputDatasets) {
            if (!this.centerIds.includes(line.centerId)) {
                this.centerIds.push(line.centerId);
            }
            if (line.subjectId != null) {
                if (!this.subjectIds.includes(line.subjectId)) {
                    this.subjectIds.push(line.subjectId);
                }
            } else {
                ids.push(line.datasetId);
                this.statusMessage = "Some of the selected datasets (id = " + ids.join(", ") + ") have no subject, can't proceed with the copy.";
                this.canCopy = false;
            }
        }
    }

    private checkImportRightsOnDatasets() {
        const hasEveryForAll: boolean = this.inputDatasets.every(ds => {
            return this.studies.find(s => s.id === ds.studyId);
        });
        if (!hasEveryForAll) {
            this.statusMessage = "You must have IMPORT right on all the studies of the selected datasets to proceed with the copy.";
            this.canCopy = false;
        }
    }

    public copy() {
        this.canCopy = false;
        this.checkRightsOnSelectedStudies(this.selectedStudy.id).then(() => {
            this.isDatasetInStudy = this.checkDatasetBelongToStudy(this.inputDatasets, this.selectedStudy.id);

            if (!this.hasRight) {
                this.statusMessage = 'Missing rights for study ' + this.selectedStudy.name + ' please make sure you have IMPORT right.';
            } else if (this.isDatasetInStudy) {
                this.statusMessage = 'Selected dataset(s) already belong to selected study.';
            } else {
                return this.copyDataService.copy(this.buildCopyData()).then(() => {
                    this.close();
                }).catch(reason => {
                    this.canCopy = false;
                    if (reason.status == 403) {
                        this.statusMessage = "You must have IMPORT right.";
                    } else if (reason.status == 422) {
                        // e.g. no subject name matching the target study's pattern could be built
                        this.statusMessage = this.extractErrorMessage(reason);
                        this.canCopy = true;
                    } else {
                        this.close();
                        throw Error(reason);
                    }
                });
            }
        });
    }

    private buildCopyData(): CopyData {
        return {
            datasets: this.inputDatasets.map(d => ({
                datasetId: d.datasetId,
                centerId: d.centerId,
                subjectId: d.subjectId
            })),
            targetStudyId: this.selectedStudy.id,
            subjects: this.subjectIds
                .map(s => ({
                    id: s,
                    newName: this.subjectIds.length == 1 ? this.subjectName : null
                }))
        };
    }

    public checkDatasetBelongToStudy(lines: InputDataset[], studyId: number) {
        return lines.some((line) => {
            return (studyId == Number(line.studyId));
        });
    }

    private async checkRightsOnSelectedStudies(id: number): Promise<void> {
        await this.hasRightsOnStudyId(id).then(res => {
            this.hasRight = res;
        });
    }

    private async hasRightsOnStudyId(studyId: number): Promise<boolean> {
        if (this.keycloakService.isUserAdmin()) {
            return Promise.resolve(true);
        } else {
            return this.studyRightsService.getMyRightsForStudy(studyId).then(rights => {
                return (rights.includes(StudyUserRight.CAN_IMPORT));
            });
        }
    }

    pickStudy(study: IdName) {
        this.selectedStudy = study;
        this.targetStudy = null;
        this.targetNameExamples = [];
        this.nameCanBeGenerated = true;
        this.noAllowedCenterIndex = false;
        if (!study) return;
        if (!this.studiesById) {
            this.studiesById = this.studyService.getStudyNamesAndCenters().then(studies =>
                new Map((studies ?? []).map(s => [s.id, s] as [number, Study])));
        }
        this.studiesById.then(studies => {
            const targetStudy: Study = studies.get(study.id);
            if (!targetStudy?.subjectNamePattern || !targetStudy.subjectNameConfig) return null;
            const accessibleCenterIds: Promise<number[]> = usesCenterIndex(targetStudy.subjectNameConfig)
                ? this.centerService.getCentersByStudyId(targetStudy.id).then(centers => (centers ?? []).map(center => center.id))
                : Promise.resolve([]);
            return accessibleCenterIds.then(centerIds => {
                if (this.selectedStudy?.id != study.id) return; // another study was picked meanwhile
                this.targetStudy = targetStudy;
                this.buildTargetNameExamples(targetStudy, centerIds);
            });
        }).catch(() => { /* no name proposal in the dialog, the backend still checks the names */ });
    }

    /**
     * Examples of names in the target study, built with the target study's prefixes and the center index
     * the backend would use (see RelatedDatasetServiceImpl.generateSubjectName()): the index of the copied
     * datasets' center in the target study or, when it has none, the only index of a center the user has
     * rights on, e.g. "TARGET-02-0001". Otherwise one example per index the user may use.
     */
    private buildTargetNameExamples(targetStudy: Study, accessibleCenterIds: number[]) {
        const config: SubjectNameConfig = targetStudy.subjectNameConfig;
        let indexes: string[] = [];
        if (usesCenterIndex(config)) {
            const allowedIndexes: string[] = allowedCenterIndexes(targetStudy, accessibleCenterIds);
            const centerIds: number[] = Array.from(new Set(this.inputDatasets.map(d => d.centerId)));
            const centerIndex: string = centerIds.length == 1 ? centerIndexForNewSubject(targetStudy, centerIds[0], allowedIndexes) : null;
            this.noAllowedCenterIndex = allowedIndexes.length == 0;
            this.nameCanBeGenerated = !!centerIndex;
            indexes = centerIndex ? [centerIndex] : allowedIndexes;
        }
        this.targetNameExamples = subjectNameExamples(targetStudy, indexes);
    }

    private extractErrorMessage(reason: any): string {
        // the copy request uses responseType 'text', so the error body is a JSON string
        try {
            const error = typeof reason.error == 'string' ? JSON.parse(reason.error) : reason.error;
            if (error?.message) return error.message;
        } catch { /* not JSON */ }
        return 'The copy could not be done.';
    }

    close() {
        this.ownRef.destroy();
    }

}
