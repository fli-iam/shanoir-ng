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

import { Component, ChangeDetectionStrategy } from '@angular/core';
import { UntypedFormGroup, FormsModule, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';

import { TaskState } from '@app/async-tasks/task.model';
import { EntityService } from '@app/shared/components/entity/entity.abstract.service';
import { MassDownloadService } from '@app/shared/mass-download/mass-download.service';
import { Selection } from '@app/studies/study/tree.service';
import {BidsDataset} from "@app/datasets/dataset/bids/dataset.bids.model";
import {BidsDatasetComponent} from "@app/datasets/dataset/bids/dataset.bids.component";

import { DicomArchiveService } from '../../import/shared/dicom-archive.service';
import { EntityComponent } from '../../shared/components/entity/entity.component.abstract';
import { StudyRightsService } from '../../studies/shared/study-rights.service';
import { StudyUserRight } from '../../studies/shared/study-user-right.enum';
import { DatasetAcquisition } from '../../dataset-acquisitions/shared/dataset-acquisition.model';
import { Dataset, DatasetMetadata } from '../shared/dataset.model';
import { DatasetService } from '../shared/dataset.service';
import { FormFooterComponent } from '../../shared/components/form-footer/form-footer.component';
import { PapayaComponent } from '../../shared/components/papaya/papaya.component';

import { MrDataset } from './mr/dataset.mr.model';
import { CommonDatasetComponent } from './common/dataset.common.component';
import { MrDatasetComponent } from './mr/dataset.mr.component';
import { EegDatasetComponent } from './eeg/dataset.eeg.component';
import { EegDataset } from './eeg/dataset.eeg.model';



@Component({
    selector: 'dataset-detail',
    templateUrl: 'dataset.component.html',
    styleUrls: ['dataset.component.css'],
    changeDetection: ChangeDetectionStrategy.Eager,
    imports: [FormsModule, ReactiveFormsModule, FormFooterComponent, CommonDatasetComponent, MrDatasetComponent, EegDatasetComponent, BidsDatasetComponent, PapayaComponent]
})

export class DatasetComponent extends EntityComponent<Dataset> {

    papayaParams: any;
    hasDownloadRight: boolean = false;
    hasAdministrateRight: boolean = false;
    public downloadState: TaskState = new TaskState();
    isMRS: boolean = false; // MR Spectroscopy
    papayaLoadCallback: () => Promise<any[]>;
    private removedAcquisitionIds: number[] = [];

    constructor(
            private datasetService: DatasetService,
            route: ActivatedRoute,
            private dicomArchiveService: DicomArchiveService,
            private studyRightsService: StudyRightsService,
            private downloadService: MassDownloadService) {
        super(route);
        this.subscriptions.push(
            this.datasetService.onAcquisitionsRemoved.subscribe(ids => this.removedAcquisitionIds = ids));
    }

    override goToParent(): void {
        if (!this.goToExaminationOfRemovedAcquisition()) super.goToParent();
    }

    override goBack(): void {
        if (!this.goToExaminationOfRemovedAcquisition()) super.goBack();
    }

    /**
     * Deleting the last dataset of an acquisition removes that acquisition too, so its page does
     * not exist anymore : the examination is then where to go once the dataset is deleted.
     *
     * @return true when the acquisition was removed and the examination reached
     */
    private goToExaminationOfRemovedAcquisition(): boolean {
        const acquisition: DatasetAcquisition = this.dataset?.datasetAcquisition;
        if (acquisition?.examination?.id && this.removedAcquisitionIds.includes(acquisition.id)) {
            this.router.navigate(['/examination/details/' + acquisition.examination.id]);
            return true;
        }
        return false;
    }

    protected getRoutingName(): string {
        return 'dataset';
    }

    get dataset(): Dataset { return this.entity; }
    set dataset(dataset: Dataset) { this.entity = dataset; }

    getService(): EntityService<Dataset> {
        return this.datasetService;
    }

    protected getTreeSelection: () => Selection = () => {
        return Selection.fromDataset(this.dataset);
    }

    initView(): Promise<void> {
        this.dicomArchiveService.clearFileInMemory();
        this.papayaLoadCallback = () => this.loadDicomInMemory();
        if (!this.dataset.updatedMetadata) this.dataset.updatedMetadata = new DatasetMetadata();
        this.isMRS = this.isSpectro(this.dataset);
        if (this.keycloakService.isUserAdmin()) {
            this.hasAdministrateRight = true;
            this.hasDownloadRight = true;
            return;
        } else {
            return this.studyRightsService.getMyRightsForStudy(this.dataset.study.id).then(rights => {
                this.hasAdministrateRight = rights.includes(StudyUserRight.CAN_ADMINISTRATE);
                this.hasDownloadRight = rights.includes(StudyUserRight.CAN_DOWNLOAD);
            });
        }
    }

    private isSpectro(dataset: Dataset): boolean {
        if (dataset.type != 'MR') return false;
        else {
            const mrDataset = dataset as MrDataset;
            if (mrDataset.updatedMrMetadata && mrDataset.updatedMrMetadata.mrDatasetNature) {
                return mrDataset.updatedMrMetadata.mrDatasetNature.includes('SPECTRO');
            } else if (mrDataset.originMrMetadata && mrDataset.originMrMetadata.mrDatasetNature) {
                return mrDataset.originMrMetadata.mrDatasetNature.includes('SPECTRO');
            } else {
                return false;
            }
        }
    }

    initEdit(): Promise<void> {
        if (!this.dataset.updatedMetadata) this.dataset.updatedMetadata = new DatasetMetadata();
        this.dataset.creationDate = new Date(this.dataset.creationDate);
        return Promise.resolve();
    }

    initCreate(): Promise<void> {
        throw new Error('Cannot create Dataset!');
    }

    buildForm(): UntypedFormGroup {
        return this.formBuilder.group({});
    }

    downloadAll() {
        this.downloadService.downloadByIds([this.dataset?.id], this.downloadState);
    }

    public loadDicomInMemory(): Promise<any[]> {
        return this.datasetService.downloadToBlob(this.id, 'dcm').then(blobReponse => {
            this.dicomArchiveService.clearFileInMemory();
            return this.dicomArchiveService.importFromZip(blobReponse.body)
                .then(() => {
                    return this.dicomArchiveService.extractFileDirectoryStructure()
                        .then(response => {
                            return this.initPapaya(response);
                        });
                });
        });
    }

    private initPapaya(dataFiles: any): Promise<any[]> {
        const buffs = [];
        Object.keys(dataFiles.files).forEach((key) => {
            buffs.push(dataFiles.files[key].async("arraybuffer"));
        });
        const promiseOfList = Promise.all(buffs);
        return promiseOfList.then((values) => {
            const params: object[] = [];
            params['binaryImages'] = [values];
            return params;
        });
    }

    public async hasEditRight(): Promise<boolean> {
        return this.keycloakService.isUserAdmin() || (this.keycloakService.isUserExpert() && this.hasAdministrateRight);
    }

    public async hasDeleteRight(): Promise<boolean> {
        return this.keycloakService.isUserAdmin() || (this.keycloakService.isUserExpert() && this.hasAdministrateRight);
    }

    downloadMetadata() {
        this.datasetService.downloadDicomMetadata(this.dataset.id);
    }

    seeDicomMetadata() {
        this.router.navigate(['/dataset/details/dicom/' + this.dataset.id]);
    }

    goToList(): void {
        this.router.navigate(['/solr-search']);
    }

    get mrDataset(): MrDataset | null {
        return this.dataset.type === 'MR' ? this.dataset as MrDataset : null;
    }

    get eegDataset(): EegDataset | null {
        return this.dataset.type === 'EEG' ? this.dataset as EegDataset : null;
    }

    get bidsDataset(): BidsDataset | null {
        return this.dataset.type === 'BIDS' ? this.dataset as BidsDataset : null;
    }
}
