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

import type { Subject } from '../shared/subject.model';
import type { SubjectService } from '../shared/subject.service';

import type { SubjectComponent } from './subject.component';

describe('SubjectComponent birth date at creation', () => {

    let componentClass: typeof SubjectComponent;
    let serviceClass: typeof SubjectService;

    beforeAll(async () => {
        // environment.ts reads window.env (assets/env.js, not loaded by the tests) as soon as it is imported
        window['env'] = window['env'] || {};
        componentClass = (await import('./subject.component')).SubjectComponent;
        serviceClass = (await import('../shared/subject.service')).SubjectService;
    });

    /** The birth date sent to the server for the one entered in the form. */
    function sentBirthDate(birthDate: Date): string {
        // no need of the form nor of the injected services here
        const component: SubjectComponent = Object.create(componentClass.prototype);
        const entity = { birthDate, study: { id: 1 } } as Subject;
        Object.defineProperty(component, 'entity', { value: entity, writable: true });
        component['setSubjectBirthDateToFirstOfJanuary']();
        const service: SubjectService = Object.create(serviceClass.prototype);
        return JSON.parse(service.stringify(component.subject)).birthDate;
    }

    it('is set to January 1st of the birth year', () => {
        expect(sentBirthDate(new Date(1980, 5, 15))).toBe('1980-01-01');
    });

    it('stays empty when it is not entered', () => {
        // was "NaN-aN-aN", refused by the server with a JSON parse error
        expect(sentBirthDate(undefined)).toBeUndefined();
        // was "1970-01-01"
        expect(sentBirthDate(null)).toBeNull();
    });
});
