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

import * as AppUtils from '../../utils/app.utils';
import { ImagesUrlUtil } from '../utils/images-url.util';
import { InstanceTagComponent } from '../components/instance-tag/instance-tag.component';


@Component({
    selector: 'header',
    templateUrl: 'header.component.html',
    changeDetection: ChangeDetectionStrategy.Eager,
    styleUrls: ['header.component.css'],
    imports: [InstanceTagComponent]
})

export class HeaderComponent {
    shanoirLogoUrl: string = ImagesUrlUtil.SHANOIR_WHITE_LOGO_PATH;
    instanceName: string = AppUtils.SHANOIR_INSTANCE_NAME;
}
