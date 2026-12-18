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
import {Component, OnDestroy, ChangeDetectionStrategy} from '@angular/core';
import { AbstractControl, UntypedFormGroup, ValidatorFn, Validators, FormsModule, ReactiveFormsModule, AsyncValidatorFn } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { NgClass } from '@angular/common';
import shajs from 'sha.js';

import { EntityService } from '@app/shared/components/entity/entity.abstract.service';
import { Selection } from '@app/studies/study/tree.service';
import { MassDownloadService } from '@app/shared/mass-download/mass-download.service';
import { TaskState } from '@app/async-tasks/task.model';
import { StudyUserRight } from '@app/studies/shared/study-user-right.enum';
import { StudyRightsService } from '@app/studies/shared/study-rights.service';

import { EntityComponent } from '../../shared/components/entity/entity.component.abstract';
import { DatepickerComponent } from '../../shared/date-picker/date-picker.component';
import { IdName } from '../../shared/models/id-name.model';
import { Option, SelectBoxComponent } from '../../shared/select/select.component';
import { Study } from '../../studies/shared/study.model';
import { StudyService } from '../../studies/shared/study.service';
import { CenterService } from '../../centers/shared/center.service';
import { ImagedObjectCategory } from '../shared/imaged-object-category.enum';
import { Subject } from '../shared/subject.model';
import { SubjectService } from '../shared/subject.service';
import { Tag } from "../../tags/tag.model";
import { dateDisplay } from "../../shared/./localLanguage/localDate.abstract";
import { isDarkColor } from "../../utils/app.utils";
import { centerIndexes, subjectNameExamples, subjectNamePrefill, subjectNameRegex, unknownCenterIndex, usesCenterIndex } from '../../studies/shared/subject-name-config.model';
import { FormFooterComponent } from '../../shared/components/form-footer/form-footer.component';
import { CheckboxComponent } from '../../shared/checkbox/checkbox.component';
import { TagInputComponent } from '../../tags/tag.input.component';
import { LocalDateFormatPipe } from '../../shared/localLanguage/localDateFormat.pipe';

@Component({
    selector: 'subject-detail',
    templateUrl: 'subject.component.html',
    styleUrls: ['subject.component.css'],
    changeDetection: ChangeDetectionStrategy.Eager,
    imports: [FormsModule, ReactiveFormsModule, NgClass, FormFooterComponent, SelectBoxComponent, DatepickerComponent, CheckboxComponent, TagInputComponent, LocalDateFormatPipe]
})

export class SubjectComponent extends EntityComponent<Subject> implements OnDestroy {

    readonly ImagedObjectCategory = ImagedObjectCategory;
    private readonly HASH_LENGTH: number = 14;
    studies: IdName[] = [];
    //isAlreadyAnonymized: boolean = false;
    firstName: string = "";
    lastName: string = "";
    subjectNamePrefix: string = "";
    pattern: RegExp = /[^:|<>&/]+/;
    private nameValidators = [Validators.required, Validators.minLength(2), Validators.maxLength(64), Validators.pattern(this.pattern)];
    dicomPatientName: string;
    downloadState: TaskState = new TaskState();
    hasDownloadRight: boolean = false;
    hasAdministrateRight: boolean = false;
    hasImportRight: boolean = false;
    importMode: string = "";
    isImporting: boolean = false;
    tags: Tag[] = [];
    studyNameForSubject: string = "";

    catOptions: Option<ImagedObjectCategory>[] = [
        new Option<ImagedObjectCategory>(ImagedObjectCategory.PHANTOM, 'Phantom'),
        new Option<ImagedObjectCategory>(ImagedObjectCategory.LIVING_HUMAN_BEING, 'Living human being'),
        new Option<ImagedObjectCategory>(ImagedObjectCategory.HUMAN_CADAVER, 'Human cadaver'),
        new Option<ImagedObjectCategory>(ImagedObjectCategory.ANATOMICAL_PIECE, 'Anatomical piece')
    ];

    genderOptions: Option<string>[] = [
        new Option<string>('F', 'Female'),
        new Option<string>('M', 'Male'),
        new Option<string>('O', 'Other'),
    ];

    public subjectTypes: Option<string>[] = [
        new Option<string>('HEALTHY_VOLUNTEER', 'Healthy Volunteer'),
        new Option<string>('PATIENT', 'Patient'),
        new Option<string>('PHANTOM', 'Phantom')
    ];

    /**
     * When the current user only has rights on some of the selected study's centers, and that
     * study's subject-name pattern embeds per-center prefixes, this regex (the pattern with only
     * the prefixes of the centers the user may act on) requires the new subject's common name to carry one of them.
     * null = no such restriction (user has every center, or the pattern doesn't use them).
     */
    private allowedCenterNameRegex: RegExp = null;
    /** The center prefixes the user is allowed to use, for the info box. Empty = no restriction. */
    protected allowedCenterPrefixes: string[] = [];
    /** Name prefilled from the subject name pattern of the selected study, replaced if another study is selected. */
    private lastNamePrefill: string = null;

    constructor(private route: ActivatedRoute,
                private subjectService: SubjectService,
                private studyService: StudyService,
                private centerService: CenterService,
                private downloadService: MassDownloadService,
                private studyRightsService: StudyRightsService,
                private userRightsService: StudyRightsService) {

        super(route);
    }

    protected getRoutingName(): string {
        return 'subject';
    }

    public get subject(): Subject { return this.entity; }
    public set subject(subject: Subject) {
        this.entity = subject;
    }

    getService(): EntityService<Subject> {
        return this.subjectService;
    }

    protected getTreeSelection: () => Selection = () => {
        return Selection.fromSubject(this.subject);
    }

    async init() {
        super.init();
        if (this.mode == 'create') {
            this.breadcrumbsService.currentStep.getPrefilledValue("firstName").then(res => {
                this.firstName = res;
                this.form.get('firstName').setValue(this.firstName);
            });
            this.breadcrumbsService.currentStep.getPrefilledValue("lastName").then(res => {
                this.lastName = res;
                this.form.get('lastName').setValue(this.lastName);
            });
            this.breadcrumbsService.currentStep.getPrefilledValue("isAlreadyAnonymized").then(res => {
                this.subject.isAlreadyAnonymized = res;
                this.toggleAnonymised(res);
            });
            this.breadcrumbsService.currentStep.getPrefilledValue("patientName").then(res => {
                this.dicomPatientName = res;
            });
            this.breadcrumbsService.currentStep.getPrefilledValue("subjectNamePrefix").then(res => {
                this.subjectNamePrefix = res;
            });
            this.isImporting = this.breadcrumbsService.isImporting();
            if (this.isImporting)
                this.importMode = this.breadcrumbsService.findImportMode();
            // At import the study is injected as a prefill (onSelectStudy() never fires), so run the
            // exact same center-prefix rights check as the standalone form, on a freshly loaded
            // full study - keeping both creation paths consistent.
            if (this.breadcrumbsService.currentStep.isPrefilled("entity")) {
                this.breadcrumbsService.currentStep.getPrefilledValue("entity").then((prefilled: Subject) => {
                    const studyId = prefilled?.study?.id;
                    if (!studyId) return;
                    this.studyService.get(studyId).then(fullStudy => {
                        this.computeCenterPrefixRestriction(fullStudy).finally(() => {
                            this.form?.get('name')?.updateValueAndValidity();
                        });
                    });
                });
            }
        }
    }

    initView(): Promise<void> {
        this.loadAllStudies();
        if (this.keycloakService.isUserAdmin()) {
            this.hasDownloadRight = true;
            this.hasAdministrateRight = true;
            this.hasImportRight = true;
            return Promise.resolve();
        } else {
            // awaited: the footer edit and delete buttons depend on these rights
            return this.studyRightsService.getMyRightsForStudy(this.subject.study.id).then(rights => {
                this.hasDownloadRight = rights.includes(StudyUserRight.CAN_DOWNLOAD);
                this.hasAdministrateRight = rights.includes(StudyUserRight.CAN_ADMINISTRATE);
                this.hasImportRight = rights.includes(StudyUserRight.CAN_IMPORT);
            });
        }
    }

    initEdit(): Promise<void> {
        this.loadAllStudies();
        this.studyService.getTagsFromStudyId(this.subject.study.id).then(tags => {
            this.subject.study.tags = tags ? tags : [];
        })
        return Promise.resolve();
    }

    initCreate(): Promise<void> {
        this.loadAllStudies();
        this.subject = new Subject();
        this.subject.imagedObjectCategory = ImagedObjectCategory.LIVING_HUMAN_BEING;
        return Promise.resolve();
    }

    buildForm(): UntypedFormGroup {
        const subjectForm = this.formBuilder.group({
            'imagedObjectCategory': [this.subject.imagedObjectCategory, [Validators.required]],
            'isAlreadyAnonymized': [this.subject.isAlreadyAnonymized],
            'name': [this.subject.name, this.nameValidators.concat([this.forbiddenNameValidator([this.subjectNamePrefix]), this.notEmptyValidator(), this.subjectNamePatternValidator()]), this.mode == 'create' ? this.uniqueSubjectNameValidatorOnName : null],
            'firstName': [this.firstName],
            'lastName': [this.lastName],
            'birthDate': [this.subject.birthDate],
            'sex': [this.subject.sex],
            'manualHemisphericDominance': [this.subject.manualHemisphericDominance],
            'languageHemisphericDominance': [this.subject.languageHemisphericDominance],
            'studyIdentifier': [this.subject.studyIdentifier],
            'physicallyInvolved': [this.subject.physicallyInvolved],
            'tags': [this.subject.tags],
            'study': [this.subject.study, (this.mode == 'view' || this.mode == 'edit') ? [] : [Validators.required]],
            'subjectType': [this.subject.subjectType, Validators.required],
            'personalComments': []
        });
        this.updateFormControl(subjectForm);
        this.subscriptions.push(
            subjectForm.get('imagedObjectCategory').valueChanges.subscribe(() => {
                this.subject.isAlreadyAnonymized = false;
                this.updateFormControl(subjectForm);
            })
        );
        this.subscriptions.push(
            subjectForm.get('isAlreadyAnonymized').valueChanges.subscribe(value => {
                this.toggleAnonymised(value);
                this.updateFormControl(subjectForm);
            })
        );
        this.subscriptions.push(
            subjectForm.get('study')!.valueChanges.subscribe(() => {
                subjectForm.get('name')!.updateValueAndValidity();
            })
        );
        if (!this.subject.name && this.subjectNamePrefix) {
            this.subject.name = this.subjectNamePrefix;
        }

        return subjectForm;
    }

    private uniqueSubjectNameValidatorOnName: AsyncValidatorFn = async (control: AbstractControl) => {
        const subjectName = (control.value ?? '').toString().trim();
        const studyId = control.parent?.get('study')?.value?.id as number | undefined;

        if (!subjectName || !studyId) return null;

        const exists = await this.subjectService.isSubjectNameExistForStudy(subjectName, studyId);
        return exists ? { unique: true } : null;
    };

    public onSelectStudy() {
        // Clear any restriction from a previously selected study right away, before the new
        // study (and the user's centers on it) are fetched, so it can't leak across selections.
        this.allowedCenterNameRegex = null;
        this.allowedCenterPrefixes = [];
        if (!this.subject.study) return;
        this.studyService.get(this.subject.study?.id).then(study => {
            this.subject.study = study;
            this.studyService.getTagsFromStudyId(this.subject.study.id).then(tags => {
                this.subject.study.tags = tags ? tags : [];
            })
            this.computeCenterPrefixRestriction(study).finally(() => {
                this.prefillNameFromPattern(study);
                this.form.get('name')?.updateValueAndValidity();
            });
        });
    }

    /**
     * Prefills the common name with the beginning required by the study's subject name pattern,
     * e.g. "STUDY-" or "STUDY-01-" when the user may only create subjects for one center.
     * A name typed by the user is kept: the name is only replaced while it is empty or still
     * the previous prefill (another study selected before).
     */
    private prefillNameFromPattern(study: Study) {
        if (this.mode != 'create') return;
        const nameControl = this.form?.get('name');
        const currentName: string = nameControl?.value ?? this.subject.name;
        if (currentName && currentName != this.lastNamePrefill) return;
        const centerIndex: string = this.allowedCenterPrefixes.length == 1 ? this.allowedCenterPrefixes[0] : null;
        const prefill: string = subjectNamePrefill(study, centerIndex) ?? '';
        this.lastNamePrefill = prefill;
        if (nameControl) {
            nameControl.setValue(prefill);
        } else {
            this.subject.name = prefill;
        }
    }

    /**
     * Restricts which center prefix a new subject's common name may carry, based on the current
     * user's per-center rights on the selected study. No-op (restriction cleared) when the user
     * has rights on every center of the study, when the study has no subject-name pattern or when
     * that pattern doesn't embed center prefixes. When none of the user's centers has a prefix, no
     * name is accepted, as by the backend.
     */
    private computeCenterPrefixRestriction(study: Study): Promise<void> {
        this.allowedCenterNameRegex = null;
        this.allowedCenterPrefixes = [];
        if (this.mode != 'create' || !study?.id || !study.subjectNamePattern
                || !usesCenterIndex(study.subjectNameConfig)) {
            return Promise.resolve();
        }
        return this.centerService.getCentersByStudyId(study.id).then(accessibleCenters => {
            const studyCenters = study.studyCenterList ?? [];
            const accessibleIds = new Set((accessibleCenters ?? []).map(c => c.id));
            // The endpoint returns every center of the study when the user isn't center-restricted.
            const hasAllCenters = studyCenters.length > 0 && studyCenters.every(sc => accessibleIds.has(sc.center.id));
            if (hasAllCenters) return;
            const allowedPrefixes = Array.from(new Set(
                studyCenters
                    .filter(sc => accessibleIds.has(sc.center.id))
                    .map(sc => sc.subjectNamePrefix)
                    .filter(prefix => prefix?.length > 0)
            ));
            // same as the backend: the name must contain the index of one of the user's centers (none: no name accepted)
            this.allowedCenterNameRegex = subjectNameRegex(study, allowedPrefixes);
            this.allowedCenterPrefixes = allowedPrefixes;
        }).catch(() => { /* leave the restriction disabled if accessible centers can't be fetched */ });
    }

    private forbiddenNameValidator(forbiddenValues: string[]): ValidatorFn {
        return (c: AbstractControl): Record<string, boolean> | null => {
            if (forbiddenValues.indexOf(c.value) !== -1) {
                return { 'subjectNamePrefix': true };
            }
            return null;
        };
    }

    /** Center indexes of the selected study, listed when an unknown one is entered. */
    get studyCenterIndexes(): string[] {
        return centerIndexes(this.subject?.study?.studyCenterList);
    }

    /**
     * One example per "Subject name prefix" custom name, with an index the user may use when the pattern has one.
     * Empty when the pattern uses the center index and the user may use none (no example would be accepted).
     */
    get subjectNamePatternExamples(): string[] {
        const study: Study = this.subject?.study;
        // a user restricted to some centers may only use their indexes, possibly none
        const restricted: boolean = !!this.allowedCenterNameRegex;
        const indexes: string[] = restricted ? this.allowedCenterPrefixes : centerIndexes(study?.studyCenterList);
        return subjectNameExamples(study, indexes.slice(0, 1));
    }

    private subjectNamePatternValidator(): ValidatorFn {
        return (c: AbstractControl): Record<string, boolean> | null => {
            const pattern = this.subject?.study?.subjectNamePattern;
            if (!pattern || !c.value) return null;
            try {
                if (!new RegExp(pattern).test(c.value)) {
                    // the most common mistake gets its own message: a center index that is not one of the study's
                    return unknownCenterIndex(this.subject.study, c.value)
                        ? { 'subjectNameUnknownCenterIndex': true }
                        : { 'subjectNamePattern': true };
                }
            } catch {
                return null;
            }
            // The user only has rights on some of the study's centers: the common name must carry
            // the prefix of one of those centers. Same rule for the standalone form and for import.
            if (this.allowedCenterNameRegex && !this.allowedCenterNameRegex.test(c.value)) {
                return { 'subjectNameCenterPrefixRight': true };
            }
            return null;
        };
    }

    private notEmptyValidator(): ValidatorFn {
        return (c: AbstractControl): Record<string, boolean> | null => {
            if (!c.value || c.value.trim().length < 2) {
                return { 'notEmptyValidator': true };
            }
            return null;
        };
    }

    private updateFormControl(formGroup: UntypedFormGroup) {
        if (formGroup.get('imagedObjectCategory').value == ImagedObjectCategory.LIVING_HUMAN_BEING && !formGroup.get('isAlreadyAnonymized').value && this.mode == 'create') {
            if (this.importMode != 'EEG') {
                formGroup.get('firstName').setValidators(this.nameValidators);
                formGroup.get('lastName').setValidators(this.nameValidators);
            }
            formGroup.get('birthDate').setValidators([Validators.required, DatepickerComponent.validator])
        } else {
            formGroup.get('firstName').setValidators([]);
            formGroup.get('lastName').setValidators([]);
            formGroup.get('birthDate').setValidators([DatepickerComponent.validator])
        }
        formGroup.get('firstName').updateValueAndValidity();
        formGroup.get('lastName').updateValueAndValidity();
        formGroup.get('birthDate').updateValueAndValidity();
        this.reloadRequiredStyles();
    }

    save(): Promise<Subject> {
        const savedDate: Date = undefined;
        if (this.mode == 'create') {
            this.subject.identifier = this.generateSubjectIdentifier();
            this.setSubjectBirthDateToFirstOfJanuary();
        }
        this.subject = { ...this.subject, study: { id: this.subject.study.id } as Study };
        return super.save()
            .then(() => { if (savedDate) this.subject.birthDate = savedDate; return this.subject; })
            .catch(reason => {
                if (savedDate) this.subject.birthDate = savedDate;
                this.consoleService.log('error', reason.error.message);
                throw reason;
            })
    }

    loadAllStudies(): void {
        this.studyService
            .getStudiesNames()
            .then(studies => {
                this.studies = studies;
                // read from the unfiltered list, the subject's study may not be importable
                this.studyNameForSubject = studies?.find(s => s.id == this.entity?.study?.id)?.name || '';
                this.userRightsService.getMyRights().then(rights => {
                    if (!this.keycloakService.isUserAdmin()) {
                        // filter studies to only those with import rights
                        this.studies = this.studies.filter(study => {
                            const studyRights = rights.get(study.id);
                            return studyRights?.includes(StudyUserRight.CAN_IMPORT);
                        });
                    }
                });
            });
    }

    private generateSubjectIdentifier(): string {
        let hash;
        if (this.humanSelected() && !this.subject.isAlreadyAnonymized) {
            hash = this.firstName + this.lastName + this.subject.birthDate;
        }
        else {
            hash = this.subject.name + this.subject.birthDate;
        }
        return this.getHash(hash);
    }

    getHash(stringToBeHashed: string): string {
        const hash = shajs('sha').update(stringToBeHashed).digest('hex');
        const hex = hash.substring(0, this.HASH_LENGTH);
        return hex;
    }

    humanSelected(): boolean {
        return this.subject.imagedObjectCategory != null
            && (this.subject.imagedObjectCategory == ImagedObjectCategory.HUMAN_CADAVER
                || this.subject.imagedObjectCategory == ImagedObjectCategory.LIVING_HUMAN_BEING);
    }

    private setSubjectBirthDateToFirstOfJanuary(): void {
        // optional for an already anonymized or a non living subject: an empty date (null when
        // prefilled from a DICOM without birth date, undefined when never entered) is set to 1970-01-01
        if (!this.subject.birthDate) {
            this.subject.birthDate = new Date(1970, 0, 1);
            return;
        }
        const newDate: Date = new Date(new Date(this.subject.birthDate).getFullYear(), 0, 1);
        this.subject.birthDate = newDate;
    }

    // as in the backend: importers and study administrators with the expert role
    public async hasEditRight(): Promise<boolean> {
        return this.keycloakService.isUserAdmin() || this.hasImportRight || (this.keycloakService.isUserExpert() && this.hasAdministrateRight);
    }

    public async hasDeleteRight(): Promise<boolean> {
        return this.keycloakService.isUserAdmin() || (this.keycloakService.isUserExpert() && this.hasAdministrateRight);
    }

    public toggleAnonymised(isAlreadyAnonymized: boolean) {
        // the name is only derived from the DICOM patient name during an import
        if (!this.dicomPatientName) return;
        this.subject.name = (this.subjectNamePrefix ? this.subjectNamePrefix : '')
            + (isAlreadyAnonymized ? this.dicomPatientName : '');
    }

    download() {
        // TODO : select study
        this.downloadService.downloadAllByStudyIdAndSubjectId(this.treeService.study.id, this.subject.id, this.downloadState);
    }

    getOnDeleteConfirmMessage(subject: Subject): string {
        let msg : string = 'Are you sure you want to finally delete the subject '
            + (subject.name + ' with id n° ' + subject.id) + ' ?';
        // the subject's own study, not this.studies: that list only holds the studies the user can import into
        const studyName: string = subject.study?.name ?? this.studies?.find(st => st.id === subject.study?.id)?.name;
        if (studyName) {
            msg += "\n\nThis subject belongs to the study " + studyName;
        }
        msg += '\n\nWarning: this action deletes ALL datasets from this subject.';
        return msg;
    }

    ngOnDestroy() {
        super.ngOnDestroy();
        this.breadcrumbsService.currentStep.addPrefilled("firstName", this.firstName);
        this.breadcrumbsService.currentStep.addPrefilled("lastName", this.lastName);
    }

    getFontColor(colorInp: string): boolean {
        return isDarkColor(colorInp);
    }

    protected readonly dateDisplay = dateDisplay;
}
