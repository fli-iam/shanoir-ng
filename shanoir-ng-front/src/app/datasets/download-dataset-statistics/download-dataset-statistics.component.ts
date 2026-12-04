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
import { UntypedFormBuilder, UntypedFormGroup, Validators, FormsModule, ReactiveFormsModule } from '@angular/forms';

import { BreadcrumbsService } from '../../breadcrumbs/breadcrumbs.service';
import { DatasetService } from '../shared/dataset.service';
import { TooltipComponent } from '../../shared/components/tooltip/tooltip.component';

@Component({
    selector: 'download-dataset-statistics',
    templateUrl: 'download-dataset-statistics.component.html',
    changeDetection: ChangeDetectionStrategy.Eager,
    imports: [FormsModule, ReactiveFormsModule, TooltipComponent]
})

export class DownloadDatasetStatisticsComponent {

    public form: UntypedFormGroup;

    constructor(private datasetService: DatasetService,
            private breadcrumbsService: BreadcrumbsService,
            private formBuilder: UntypedFormBuilder) {

        setTimeout(() => {
            breadcrumbsService.currentStepAsMilestone();
            breadcrumbsService.currentStep.label = 'Download statistics';
        });
        this.buildForm();
    }

    downloadDatasetStatistics(): void {
        this.datasetService.downloadDatasetStatistics(this.form.get('studyNameInRegExp').value,
                                                this.form.get('studyNameOutRegExp').value,
                                                this.form.get('subjectNameInRegExp').value,
                                                this.form.get('subjectNameOutRegExp').value);
    }

    buildForm(): void {
        this.form = this.formBuilder.group({
            'studyNameInRegExp': ['', [Validators.maxLength(255)]],
            'studyNameOutRegExp': ['', [Validators.maxLength(255)]],
            'subjectNameInRegExp': ['', [Validators.maxLength(255)]],
            'subjectNameOutRegExp': ['', [Validators.maxLength(255)]],
        });
    }

    formErrors(field: string): any {
        if (!this.form) return;
        const control = this.form.get(field);
        if (control && control.touched && !control.valid) {
            return control.errors;
        }
    }

    hasError(fieldName: string, errors: string[]) {
        const formError = this.formErrors(fieldName);
        if (formError) {
            for(const errorName of errors) {
                if(formError[errorName]) return true;
            }
        }
        return false;
    }
}
