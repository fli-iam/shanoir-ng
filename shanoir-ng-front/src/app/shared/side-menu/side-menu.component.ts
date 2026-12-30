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
import { DatePipe } from '@angular/common';
import { AnimationCallbackEvent, Component, DestroyRef, ChangeDetectionStrategy } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink, RouterLinkActive } from '@angular/router';

import { AccessRequestService } from '@app/users/access-request/access-request.service';

import { environment } from '../../../environments/environment';
import { VERSION } from '../../../environments/version';
import { DatasetAcquisitionService } from '../../dataset-acquisitions/shared/dataset-acquisition.service';
import { SolrService } from '../../solr/solr.service';
import { StudyService } from '../../studies/shared/study.service';
import { UserService } from '../../users/shared/user.service';
import { ConfirmDialogService } from "../components/confirm-dialog/confirm-dialog.service";
import { LoadingBarComponent } from '../components/loading-bar/loading-bar.component';
import { ConsoleService } from '../console/console.service';
import { KeycloakService } from '../keycloak/keycloak.service';
import { NotificationsService } from '../notifications/notifications.service';
import { ImagesUrlUtil } from '../utils/images-url.util';
import { InstanceTagComponent } from '../components/instance-tag/instance-tag.component';


@Component({
    selector: 'side-menu',
    templateUrl: 'side-menu.component.html',
    styleUrls: ['side-menu.component.css', environment.production ? 'prod.css' : 'dev.css'],
    changeDetection: ChangeDetectionStrategy.Eager,
    imports: [RouterLink, RouterLinkActive, LoadingBarComponent, DatePipe, InstanceTagComponent]
})

export class SideMenuComponent {

    public shanoirLogoUrl: string = ImagesUrlUtil.SHANOIR_WHITE_LOGO_PATH;
    public username: string = "";
    public userId: number = 0;
    public state: SideMenuState;
    public VERSION = VERSION;
    private sessionKey: string = KeycloakService.auth.userId + 'menuState';
    protected accessRequestsToValidate: number;



    constructor(
            public keycloakService: KeycloakService,
            private solrService: SolrService,
            private datasetAcquisitionService: DatasetAcquisitionService,
            private consoleService: ConsoleService,
            public notificationsService: NotificationsService,
            private studyService: StudyService,
            private accessRequestService: AccessRequestService,
            private confirmDialogService: ConfirmDialogService,
            private userService: UserService,
            private destroyRef: DestroyRef) {

        if (KeycloakService.auth.authz && KeycloakService.auth.authz.tokenParsed) {
            this.username = KeycloakService.auth.authz.tokenParsed.name;
            this.userId = KeycloakService.auth.userId;
        }

        const storedState = sessionStorage.getItem(this.sessionKey);
        if (storedState) this.state = JSON.parse(storedState) as SideMenuState;
        else this.state = new SideMenuState();

        this.accessRequestService.accessRequets
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe(nb => {
            if (nb) {
                this.accessRequestsToValidate = nb;
            } else {
                this.accessRequestsToValidate = 0;
            }
        });
    }

    logout(event: Event): void {
        event.preventDefault();
        this.keycloakService.logout();
    }

    isAuthenticated(): boolean {
        return KeycloakService.auth.loggedIn;
    }

    isUserAdmin(): boolean {
        return this.keycloakService.isUserAdmin();
    }

    canUserImportFromPACS(): boolean {
        return this.keycloakService.canUserImportFromPACS();
    }

    indexToSolr() {
        this.confirmDialogService.confirm('Index solr',
            'Indexing Solr can take some time, it won\'t be available during this time. Are you sure ?')
            .then(userChoice => {
                if (userChoice) {
                    this.solrService.indexAll().then(() => {
                        this.consoleService.log('info', 'Indexation launched !');
                    });
                }
            });
    }

    /**
     * Cleans up the acquisitions emptied before their removal was proposed on dataset deletion.
     * The list is fetched first so that the administrator sees what would be deleted.
     */
    cleanUpEmptyAcquisitions() {
        this.datasetAcquisitionService.getEmpty().then(empty => {
            if (empty.length == 0) {
                this.consoleService.log('info', 'No empty dataset acquisition to clean up.');
                return;
            }
            this.confirmDialogService.confirm('Clean up empty acquisitions',
                'The following ' + empty.length + ' dataset acquisition(s) hold no dataset anymore and would be deleted : '
                + empty.map(acquisition => '"' + acquisition.name + '" (id n° ' + acquisition.id + ')').join(', ')
                + '.<br/><br/>Are you sure ?')
                .then(userChoice => {
                    if (userChoice) {
                        this.datasetAcquisitionService.deleteEmpty().then(deleted => {
                            this.consoleService.log('info', deleted.length + ' empty dataset acquisition(s) deleted',
                                ['ids : ' + deleted.join(', ')]);
                        });
                    }
                });
        });
    }

    downloadUserStatistics() {
        this.userService.downloadUserStatistics();
    }

    duasToSign(): number {
        return this.studyService.duasToSign;
    }

    studiesToApprove(): number {
        return this.studyService.draftStudies;
    }

    saveState() {
        sessionStorage.setItem(this.sessionKey, JSON.stringify(this.state));
    }

    setSubmenuHeight(event: AnimationCallbackEvent) {
        const el = event.target as HTMLElement;
        el.style.setProperty('--submenu-height', `${el.scrollHeight}px`);
    }
}

export class SideMenuState {

    public dataOpened: boolean = false;
    public precOpened: boolean = false;
    public eqOpened: boolean = false;
    public uploadOpened: boolean = false;
    public adminOpened: boolean = false;
    public notifOpened: boolean = false;
    public jobsOpened: boolean = true;
}
