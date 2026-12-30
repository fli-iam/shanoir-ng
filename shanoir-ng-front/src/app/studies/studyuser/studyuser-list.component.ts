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
import { Component, forwardRef, inject, Input, OnChanges, SimpleChanges, ViewChild, ChangeDetectionStrategy } from '@angular/core';
import { ControlValueAccessor, FormsModule, NG_VALUE_ACCESSOR } from '@angular/forms';

import { ConsoleService } from '@app/shared/console/console.service';
import { DatepickerComponent } from '@app/shared/date-picker/date-picker.component';
import { LocalDateFormatPipe } from '@app/shared/localLanguage/localDateFormat.pipe';
import { IdName } from '@app/shared/models/id-name.model';
import { AccessRequestService } from '@app/users/access-request/access-request.service';

import { Center } from '../../centers/shared/center.model';
import { CheckboxComponent } from '../../shared/checkbox/checkbox.component';
import { Mode } from '../../shared/components/entity/entity.component.abstract';
import { BrowserPaging } from '../../shared/components/table/browser-paging.model';
import { ColumnDefinition } from '../../shared/components/table/column.definition.type';
import { Page } from '../../shared/components/table/pageable.model';
import { TableComponent } from '../../shared/components/table/table.component';
import { TooltipComponent } from '../../shared/components/tooltip/tooltip.component';
import { KeycloakService } from '../../shared/keycloak/keycloak.service';
import { Option, SelectBoxComponent } from '../../shared/select/select.component';
import { User } from '../../users/shared/user.model';
import { capitalsAndUnderscoresToDisplayable } from '../../utils/app.utils';
import { StudyCenter } from '../shared/study-center.model';
import { StudyUserRight } from '../shared/study-user-right.enum';
import { StudyUser } from '../shared/study-user.model';
import { Study } from '../shared/study.model';

@Component({
    selector: 'studyuser-list',
    templateUrl: 'studyuser-list.component.html',
    styleUrls: ['studyuser-list.component.css'],
    providers: [
        {
            provide: NG_VALUE_ACCESSOR,
            useExisting: forwardRef(() => StudyUserListComponent),
            multi: true,
        }
    ],
    changeDetection: ChangeDetectionStrategy.Eager,
    imports: [FormsModule, TooltipComponent, SelectBoxComponent, TableComponent, CheckboxComponent, LocalDateFormatPipe, DatepickerComponent],
})

export class StudyUserListComponent implements ControlValueAccessor, OnChanges {

    studyUserList: StudyUser[] = [];
    @Input() mode: Mode;
    @Input() users: User[] = [];
    @Input() studies: Study[] = [];
    @Input() study: Study;
    @Input() studyCenters: StudyCenter[] = [];
    /** The connected user administrates this study (CAN_ADMINISTRATE), see StudyComponent.isStudyAdmin */
    @Input() isStudyAdmin: boolean = false;
    protected consoleService: ConsoleService;
    centers: Center[] = [];
    studyOptions: Option<Study>[];
    private browserPaging: BrowserPaging<StudyUser>;
    columnDefs: ColumnDefinition[];
    @ViewChild('memberTable', { static: false }) table: TableComponent;
    private freshlyAddedMe: boolean = false;
    private studyUserBackup: StudyUser[] = [];
    panelStudyUser: StudyUser;
    StudyUserRight = StudyUserRight;
    isAdmin: boolean;
    private isExpert: boolean;
    invitationMail: string;
    invitationFunction: string;
    newUser: User[] = [];
    minExpirationDate: Date = new Date();

    private onTouchedCallback = () => { return; };
    private onChangeCallback: (any) => void = () => { return; };

    constructor(private keycloakService: KeycloakService,
                protected accessRequestService: AccessRequestService) {
        this.isAdmin = keycloakService.isUserAdmin();
        this.isExpert = keycloakService.isUserExpert();
        this.consoleService = inject(ConsoleService);
    }

    ngOnChanges(changes: SimpleChanges): void {
        if (changes.studies && this.studies) {
            this.studyOptions = this.studies.map(study => {
                const option: Option<Study> = new Option<Study>(study, study.name);
                option.disabled = !!this.studyUserList?.find(su => su.studyId == study.id || su.study?.id == study.id);
                return option;
            });
        }
        if (changes.mode) {
            this.createColumnDefs(this.mode != 'view');
        }
        if (changes.studyCenters) {
            this.centers = this.studyCenters?.map(sc => sc.center);
            this.studyUserList?.forEach(su => {
                su.centers = su.centers?.filter(suc => this.centers.findIndex(c => c.id == suc.id) > -1);
            });
        }
    }

    writeValue(obj: any): void {
        this.studyUserList = obj ? obj : [];
        this.studyUserList?.forEach(su => {
            su.centers = su.centers?.filter(suc => this.centers.findIndex(c => c.id == suc.id) > -1);
        });
        this.studyUserBackup = [...this.studyUserList];
        this.browserPaging = new BrowserPaging(this.studyUserList, this.columnDefs);
        this.getPage = (pageable) => Promise.resolve(this.browserPaging.getPage(pageable));
    }

    registerOnChange(fn: any): void {
        this.onChangeCallback = fn;
    }

    registerOnTouched(fn: any): void {
        this.onTouchedCallback = fn;
    }

    getPage: (FilterablePageable) => Promise<Page<StudyUser>> = () => Promise.resolve(new Page());

    isMe(user: User): boolean {
        return user.id == KeycloakService.auth.userId;
    }

    /** Mirrors the backend study update rule: an administrator, or an expert administrating the study */
    get canManageMembers(): boolean {
        return this.isAdmin || (this.isExpert && this.isStudyAdmin);
    }

    disableEdit(studyUser: StudyUser): boolean {
        return !this.freshlyAddedMe && studyUser.userId == KeycloakService.auth.userId;
    }

    private createColumnDefs(deleteButton: boolean) {
        this.columnDefs = [
            { headerName: 'Username', field: 'userName', width: '200px' },
            // { headerName: 'First Name', field: 'user.firstName' },
            // { headerName: 'Last Name', field: 'user.lastName' },
            // { headerName: 'Email', field: 'user.email', width: '200%' },
            { headerName: 'Role', field: 'user.role.displayName', width: '180px', defaultSortCol: true },
            { headerName: 'Confirmed', field: 'confirmed', type: 'boolean', editable: false, width: '54px', disableSorting: true},
            // { headerName: 'Centers', type: 'boolean', editable: false, width: '54px', disableSorting: true,
            //     cellRenderer: (params: any) => !params.data.centers || params.data.centers.length == 0},
            { headerName: 'Expiration', type: 'date', field: 'expirationDate', width: '120px' },
            { headerName: 'Can see all', type: 'boolean', editable: false, width: '54px', disableSorting: true,
                //onEdit: (su: StudyUser, value: boolean) => this.onEditRight(StudyUserRight.CAN_SEE_ALL, su, value),
                cellRenderer: (params: any) => params.data.studyUserRights.includes(StudyUserRight.CAN_SEE_ALL)},
            { headerName: 'Can download', type: 'boolean', editable: (su: StudyUser) => !this.disableEdit(su), disableSorting: true,
                onEdit: (su: StudyUser, value: boolean) => this.onEditRight(StudyUserRight.CAN_DOWNLOAD, su, value),
                cellRenderer: (params: any) => params.data.studyUserRights.includes(StudyUserRight.CAN_DOWNLOAD)},
            { headerName: 'Can import', type: 'boolean', editable: (su: StudyUser) => !this.disableEdit(su), disableSorting: true,
                onEdit: (su: StudyUser, value: boolean) => this.onEditRight(StudyUserRight.CAN_IMPORT, su, value),
                cellRenderer: (params: any) => params.data.studyUserRights.includes(StudyUserRight.CAN_IMPORT)},
            { headerName: 'Can execute', type: 'boolean', editable: (su: StudyUser) => !this.disableEdit(su), disableSorting: true,
                onEdit: (su: StudyUser, value: boolean) => this.onEditRight(StudyUserRight.CAN_EXECUTE, su, value),
                cellRenderer: (params: any) => params.data.studyUserRights.includes(StudyUserRight.CAN_EXECUTE)},
            { headerName: 'Can annotate', type: 'boolean', editable: (su: StudyUser) => !this.disableEdit(su), disableSorting: true,
                onEdit: (su: StudyUser, value: boolean) => this.onEditRight(StudyUserRight.CAN_ANNOTATE, su, value),
                cellRenderer: (params: any) => params.data.studyUserRights.includes(StudyUserRight.CAN_ANNOTATE)},
            { headerName: 'Can review', type: 'boolean', editable: (su: StudyUser) => !this.disableEdit(su), disableSorting: true,
                onEdit: (su: StudyUser, value: boolean) => this.onEditRight(StudyUserRight.CAN_ANNOTATE_REVIEW, su, value),
                cellRenderer: (params: any) => params.data.studyUserRights.includes(StudyUserRight.CAN_ANNOTATE_REVIEW)},
            { headerName: 'Can admin', type: 'boolean',  disableSorting: true, editable: (su: StudyUser) => su.user && su.user.role.displayName != 'User' && !this.disableEdit(su),
                onEdit: (su: StudyUser, value: boolean) => this.onEditRight(StudyUserRight.CAN_ADMINISTRATE, su, value),
                cellRenderer: (params: any) => params.data.studyUserRights.includes(StudyUserRight.CAN_ADMINISTRATE), },
            // { headerName: 'Receive Import Mail', type: 'boolean', field: 'receiveNewImportReport', editable: true, width: '54px' },
            // { headerName: 'Receive Member Mail', type: 'boolean', field: 'receiveStudyUserReport', editable: true, width: '54px' },
        ];
        if (deleteButton && !this.study?.isDraft) {
            this.columnDefs.push({ headerName: '', type: 'button', awesome: 'fa-regular fa-trash-can', action: this.removeStudyUser, editable: (su: StudyUser) => !this.disableEdit(su)});
        }
    }

    /**
     * On select/unselect given right for the given study user
     */
    onEditRight(right: StudyUserRight, su: StudyUser, selected: boolean) {
        if (!su.studyUserRights.includes(right) && selected) {
            su.studyUserRights.push(right);
        }
        else if (su.studyUserRights.includes(right) && !selected) {
            const index = su.studyUserRights.indexOf(right, 0);
            if (index > -1) su.studyUserRights.splice(index, 1);
        }
        // Study admins have no expiration date (the backend drops it on save)
        if (right == StudyUserRight.CAN_ADMINISTRATE && selected) {
            su.expirationDate = null;
        }
        this.onStudyUserEdit();
    }

    onEditCenter(center: Center, su: StudyUser, selected: boolean) {
        if (!su.centers) su.centers = [];
        const index: number = su.centers.findIndex(c => c.id == center.id)
        if (!su.centers.find(c => c.id == center.id) && selected) {
            su.centers.push(center);
        }
        else if (index > -1 && !selected) {
            su.centers.splice(index, 1);
        }
        this.onStudyUserEdit();
    }

    /**
     * Study admins have no expiration date, so the field is hidden for them
     */
    showExpiration(su: StudyUser): boolean {
        return (!!su.expirationDate || this.mode != 'view')
            && !su.studyUserRights.includes(StudyUserRight.CAN_ADMINISTRATE);
    }

    onExpirationChange(su: StudyUser, expiration: Date) {
        su.expirationDate = expiration;
        this.onStudyUserEdit();
    }

    hasCenter(center: Center, su: StudyUser): boolean {
        return !!su.centers?.find(c => c.id == center.id);
    }

    onUserClick(studyUser: any) {
        studyUser = studyUser as StudyUser;
        if (this.panelStudyUser && (this.panelStudyUser.id == studyUser.id)) {
            this.closePanel();
        } else {
            this.openPanel(studyUser);
        }
    }

    openPanel(studyUser: StudyUser) {
        this.panelStudyUser = studyUser;
    }

    closePanel() {
        this.panelStudyUser = null;
    }

    private removeStudyUser = (item: StudyUser) => {
        const index: number = this.studyUserList.indexOf(item);
        if (index !== -1) {
            this.studyUserList.splice(index, 1);
        }
        this.newUser = this.newUser.filter(user => user !== item.user);
        this.browserPaging.setItems(this.studyUserList);
        this.table.refresh();
        this.onChangeCallback(this.studyUserList);
        this.onTouchedCallback();
        StudyUser.completeMember(item, this.users);
        this.closePanel();
    }

    onStudyUserEdit() {
        this.onChangeCallback(this.studyUserList);
        this.onTouchedCallback();
    }

    enumStrToStr(studyStatus: string) {
        return capitalsAndUnderscoresToDisplayable(studyStatus);
    }

    onStudyAdd(selectedStudy: Study) {
        if (!selectedStudy) {
            return;
        }
        if (!this.studyUserList.find(su => su.study?.id == selectedStudy.id)){
            return;
        }
        this.addStudy(selectedStudy);
    }

    addStudy(selectedStudy: Study, rights: StudyUserRight[] = [StudyUserRight.CAN_SEE_ALL]) {
        if (this.studyOptions) {
            const option = this.studyOptions.find(opt => opt.value.id == selectedStudy.id);
            if (option) option.disabled = true;
        }

        const backedUpStudyUser: StudyUser = this.studyUserBackup.find(su => su.study?.id == selectedStudy.id);
        if (backedUpStudyUser) {
            this.studyUserList.unshift(backedUpStudyUser);
        } else {
            const studyUser: StudyUser = new StudyUser();
            studyUser.study = selectedStudy;
            studyUser.receiveStudyUserReport = false;
            studyUser.receiveNewImportReport = false;
            studyUser.studyUserRights = rights;
            studyUser.completeMember(this.users);
            this.studyUserList.unshift(studyUser);
        }
        this.browserPaging.setItems(this.studyUserList);
        this.table.refresh();
        this.onChangeCallback(this.studyUserList);
        this.onTouchedCallback();
    }

    onToggleAllCenters(check: boolean) {
        if(!check) {
            this.panelStudyUser.centers = [...this.centers];
        } else {
            this.panelStudyUser.centers = [];
        }
    }

    public inviteUser() {
        const study = new IdName(this.study.id, this.study.name);
        this.accessRequestService.inviteUser(this.invitationMail, this.invitationFunction, study).then(request => {
            if (!request) {
                this.consoleService.log('info', "No user found with such email, an invitation was sent.");
            } else {
                this.addUser(request.user);
            }
        }).catch(() =>  {
            this.consoleService.log('error', "No user found with such login, please check the user information or use its email.");
        });
    }

    public addUser(selectedUser: User, rights: StudyUserRight[] = [StudyUserRight.CAN_SEE_ALL]) {
        if (!selectedUser) {
            return;
        }
        if (this.studyUserList.filter(user => user.userId == selectedUser.id).length > 0){
            this.consoleService.log('warn', "User already in the list.");
            return;
        }
        if (this.isMe(selectedUser)) {
            this.freshlyAddedMe = true;
        }
        const backedUpStudyUser: StudyUser = this.studyUserBackup.filter(su => su.userId == selectedUser.id)[0];
        if (backedUpStudyUser) {
            this.studyUserList.unshift(backedUpStudyUser);
            this.panelStudyUser = backedUpStudyUser;
        } else {
            const studyUser: StudyUser = new StudyUser();
            studyUser.userId = selectedUser.id;
            studyUser.userName = selectedUser.username;
            studyUser.receiveStudyUserReport = false;
            studyUser.receiveNewImportReport = false;
            studyUser.studyUserRights = rights;
            studyUser.completeMember(this.users);
            this.studyUserList.unshift(studyUser);
            this.panelStudyUser = studyUser;
        }
        this.newUser.unshift(this.studyUserList.at(0).user)
        this.browserPaging.setItems(this.studyUserList);
        this.table.refresh();
        this.onChangeCallback(this.studyUserList);
        this.onTouchedCallback();
    }

    protected getLoggedUserId(): number {
        return this.keycloakService.getUserId();
    }

    protected save(){
        this.newUser = [];
    }
 }
