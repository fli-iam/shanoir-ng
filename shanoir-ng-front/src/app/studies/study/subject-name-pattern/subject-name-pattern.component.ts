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
import { ChangeDetectionStrategy, Component, EventEmitter, Input, Output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';

import { CheckboxComponent } from '../../../shared/checkbox/checkbox.component';
import { Mode } from '../../../shared/components/entity/entity.component.abstract';
import { StudyCenter } from '../../shared/study-center.model';
import { centerIndexes, firstNamePrefix, isSubjectNamePatternEnabled, nonBlankCustomPrefixes, SubjectNameConfig,
    SubjectNamePrefixType, usesCenterIndex, withSubjectNameDefaults }
    from '../../shared/subject-name-config.model';

/**
 * "Subject Name Pattern" block of the study form: edits the study's SubjectNameConfig and
 * previews the resulting subject common name. The config is edited in place and emitted on
 * every change, so that the study form can mark itself dirty.
 */
@Component({
    selector: 'subject-name-pattern',
    templateUrl: 'subject-name-pattern.component.html',
    styleUrls: ['subject-name-pattern.component.css'],
    changeDetection: ChangeDetectionStrategy.Eager,
    imports: [FormsModule, RouterLink, CheckboxComponent]
})
export class SubjectNamePatternComponent {

    @Input() config: SubjectNameConfig;
    @Input() mode: Mode;
    @Input() studyName: string;
    @Input() studyCenterList: StudyCenter[] = [];
    /** Errors of the config returned by the server when the study was saved (422), shown until the config is changed. */
    @Input() serverErrors: string[] = [];
    @Output() configChange: EventEmitter<SubjectNameConfig> = new EventEmitter();

    readonly idLengths: number[] = [2, 3, 4, 5, 6, 7, 8];

    /** Center index shown in the preview, picked once at random and kept while it still exists. */
    private previewCenterIndex: string = null;

    get enabled(): boolean {
        return isSubjectNamePatternEnabled(this.config);
    }

    get customPrefixesMissing(): boolean {
        return this.enabled && this.config.prefixType == 'CUSTOM' && nonBlankCustomPrefixes(this.config).length == 0;
    }

    /** The pattern uses the center index, but no center has one yet: no name could be given. */
    get centerIndexMissing(): boolean {
        return usesCenterIndex(this.config) && centerIndexes(this.studyCenterList).length == 0;
    }

    onEnabledChange(enabled: boolean) {
        const config: SubjectNameConfig = this.config ?? new SubjectNameConfig();
        if (enabled) {
            withSubjectNameDefaults(config);
            // re-enabling keeps the previous settings, which are kept while disabled;
            // the center index is left to the user ("Use center index" unchecked by default)
            config.prefixType = nonBlankCustomPrefixes(config).length > 0 ? 'CUSTOM' : 'STUDY_NAME';
        } else {
            config.prefixType = null;
        }
        this.config = config;
        this.onChange();
    }

    onPrefixTypeChange(prefixType: SubjectNamePrefixType) {
        this.config.prefixType = prefixType;
        if (prefixType == 'CUSTOM' && nonBlankCustomPrefixes(this.config).length == 0) {
            // default custom prefix: the study name, to be edited
            this.config.customPrefixes = [this.studyName?.trim() ?? ''];
        }
        this.onChange();
    }

    addCustomPrefix() {
        this.config.customPrefixes.push('');
        this.onChange();
    }

    removeCustomPrefix(index: number) {
        this.config.customPrefixes.splice(index, 1);
        this.onChange();
    }

    onChange() {
        this.configChange.emit(this.config);
    }

    /** Example of a subject common name with the current configuration. */
    get preview(): string {
        const config: SubjectNameConfig = this.config;
        const prefix: string = firstNamePrefix(config, this.studyName) ?? (config.prefixType == 'CUSTOM' ? 'CustomPrefix' : 'StudyName');
        const numeric: boolean = config.idType == 'NUMERIC';
        const sample: string = (numeric ? '84271937' : 'A8f2K5qZ').substring(0, config.idLength).padEnd(config.idLength, numeric ? '0' : 'x');
        const centerIndex: string = config.useCenterPrefix ? this.getPreviewCenterIndex() : null;
        return prefix + (centerIndex ? config.separator + centerIndex : '') + config.separator + sample;
    }

    private getPreviewCenterIndex(): string {
        const indexes: string[] = centerIndexes(this.studyCenterList);
        if (!indexes.length) {
            this.previewCenterIndex = null;
        } else if (!this.previewCenterIndex || !indexes.includes(this.previewCenterIndex)) {
            this.previewCenterIndex = indexes[Math.floor(Math.random() * indexes.length)];
        }
        return this.previewCenterIndex;
    }
}
