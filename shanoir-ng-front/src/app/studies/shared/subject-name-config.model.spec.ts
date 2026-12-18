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

import {
    allowedCenterIndexes,
    centerIndexForNewSubject,
    SubjectNameConfig,
    subjectNameExamples,
    SubjectNamePatternStudy,
    subjectNamePrefill,
    subjectNameRegex,
    unknownCenterIndex,
    withSubjectNameDefaults
} from './subject-name-config.model';

/**
 * Same rules as SubjectNamePatternsTest of the studies microservice and of ShanoirUploader:
 * the three implementations must accept the same names.
 */
describe('subject name pattern', () => {

    function config(fields: Partial<SubjectNameConfig>): SubjectNameConfig {
        return Object.assign(new SubjectNameConfig(), fields);
    }

    /** Centers 1 (index 01) and 2 (index 02), and 3: an acquisition center without index. */
    function study(subjectNameConfig: SubjectNameConfig, name: string = 'STUDY'): SubjectNamePatternStudy {
        return {
            name,
            subjectNameConfig,
            studyCenterList: [
                { center: { id: 1 }, subjectNamePrefix: '01' },
                { center: { id: 2 }, subjectNamePrefix: '02' },
                { center: { id: 3 } }
            ]
        };
    }

    const customWithIndex: SubjectNameConfig = config({
        prefixType: 'CUSTOM', customPrefixes: ['A.B', 'C', ' '], separator: '-', idLength: 4, idType: 'NUMERIC', useCenterPrefix: true
    });
    const studyNameWithoutIndex: SubjectNameConfig = config({
        prefixType: 'STUDY_NAME', separator: '_', idLength: 3, idType: 'ALPHANUMERIC', useCenterPrefix: false
    });

    describe('subjectNameRegex', () => {

        it('is the regex built by the server, with escaped prefixes', () => {
            expect(subjectNameRegex(study(customWithIndex), ['01', '02']).source).toBe('^(A\\.B|C)-(01|02)-[0-9]{4}$');
            expect(subjectNameRegex(study(studyNameWithoutIndex), []).source).toBe('^STUDY_[A-Za-z0-9]{3}$');
        });

        it('escapes the regex special characters of the center indexes', () => {
            expect(subjectNameRegex(study(customWithIndex), ['0+1']).test('C-0+1-0042')).toBeTrue();
            expect(subjectNameRegex(study(customWithIndex), ['0+1']).test('C-001-0042')).toBeFalse();
        });

        it('accepts only the given center indexes', () => {
            const regex: RegExp = subjectNameRegex(study(customWithIndex), ['01']);
            expect(regex.test('A.B-01-0042')).toBeTrue();
            expect(regex.test('C-01-0042')).toBeTrue();
            expect(regex.test('C-02-0042')).toBeFalse();
            expect(regex.test('C-0042')).toBeFalse();
            expect(regex.test('AxB-01-0042')).toBeFalse();
            expect(regex.test('C-01-00A2')).toBeFalse();
        });

        it('accepts no name without any center index when the pattern uses it', () => {
            const regex: RegExp = subjectNameRegex(study(customWithIndex), []);
            expect(regex.test('C-01-0042')).toBeFalse();
            expect(regex.test('C-0042')).toBeFalse();
        });

        it('is null without pattern or prefix', () => {
            expect(subjectNameRegex(study(config({ prefixType: null })), [])).toBeNull();
            expect(subjectNameRegex(study(null), [])).toBeNull();
            expect(subjectNameRegex(study(config({ prefixType: 'CUSTOM', customPrefixes: ['', ' '] })), [])).toBeNull();
            expect(subjectNameRegex(study(studyNameWithoutIndex, ''), [])).toBeNull();
        });
    });

    describe('subjectNameExamples', () => {

        it('gives one example per prefix and center index', () => {
            expect(subjectNameExamples(study(customWithIndex), ['01'])).toEqual(['A.B-01-0001', 'C-01-0001']);
            expect(subjectNameExamples(study(customWithIndex), ['01', '02']))
                .toEqual(['A.B-01-0001', 'A.B-02-0001', 'C-01-0001', 'C-02-0001']);
        });

        it('gives no example without any center index when the pattern uses it', () => {
            expect(subjectNameExamples(study(customWithIndex), [])).toEqual([]);
        });

        it('uses the study name without center index', () => {
            expect(subjectNameExamples(study(studyNameWithoutIndex), [])).toEqual(['STUDY_001']);
            expect(subjectNameExamples(study(studyNameWithoutIndex), ['01'])).toEqual(['STUDY_001']);
        });

        it('gives no example without pattern', () => {
            expect(subjectNameExamples(study(null), ['01'])).toEqual([]);
        });

        it('gives examples accepted by the regex', () => {
            const regex: RegExp = subjectNameRegex(study(customWithIndex), ['02']);
            subjectNameExamples(study(customWithIndex), ['02']).forEach(example => expect(regex.test(example)).toBeTrue());
        });
    });

    describe('subjectNamePrefill', () => {

        it('starts the name with the first prefix and the center index', () => {
            expect(subjectNamePrefill(study(customWithIndex), '02')).toBe('A.B-02-');
        });

        it('leaves out a missing or unknown center index', () => {
            expect(subjectNamePrefill(study(customWithIndex))).toBe('A.B-');
            expect(subjectNamePrefill(study(customWithIndex), '99')).toBe('A.B-');
        });

        it('leaves out the center index when the pattern does not use it', () => {
            expect(subjectNamePrefill(study(studyNameWithoutIndex), '01')).toBe('STUDY_');
        });

        it('is null without pattern', () => {
            expect(subjectNamePrefill(study(null), '01')).toBeNull();
        });
    });

    describe('unknownCenterIndex', () => {

        it('finds the unknown center index of a name otherwise right', () => {
            expect(unknownCenterIndex(study(customWithIndex), 'C-99-0001')).toBe('99');
        });

        it('is null for a known center index, another mistake or a pattern without center index', () => {
            expect(unknownCenterIndex(study(customWithIndex), 'C-01-0001')).toBeNull();
            expect(unknownCenterIndex(study(customWithIndex), 'X-99-0001')).toBeNull();
            expect(unknownCenterIndex(study(customWithIndex), 'C-99-01')).toBeNull();
            expect(unknownCenterIndex(study(studyNameWithoutIndex), 'STUDY_99_001')).toBeNull();
            expect(unknownCenterIndex(study(customWithIndex), '')).toBeNull();
        });
    });

    describe('center index of a new subject', () => {

        it('keeps the indexes of the accessible centers only, ignoring the centers without index', () => {
            expect(allowedCenterIndexes(study(customWithIndex), [1, 2, 3])).toEqual(['01', '02']);
            expect(allowedCenterIndexes(study(customWithIndex), [2, 3])).toEqual(['02']);
            expect(allowedCenterIndexes(study(customWithIndex), [3])).toEqual([]);
        });

        it('uses the index of the subject\'s center when the user may use it', () => {
            expect(centerIndexForNewSubject(study(customWithIndex), 2, ['01', '02'])).toBe('02');
        });

        it('uses the only index the user may use for a center without index or with another index', () => {
            // e.g. a new acquisition center of a subject followed by a center of the user
            expect(centerIndexForNewSubject(study(customWithIndex), 3, ['02'])).toBe('02');
            expect(centerIndexForNewSubject(study(customWithIndex), 1, ['02'])).toBe('02');
            expect(centerIndexForNewSubject(study(customWithIndex), 42, ['02'])).toBe('02');
        });

        it('lets the user choose between several indexes', () => {
            expect(centerIndexForNewSubject(study(customWithIndex), 3, ['01', '02'])).toBeNull();
            expect(centerIndexForNewSubject(study(customWithIndex), 3, [])).toBeNull();
        });
    });

    describe('withSubjectNameDefaults', () => {

        it('fills the missing settings only', () => {
            const filled: SubjectNameConfig = withSubjectNameDefaults(
                { prefixType: 'CUSTOM', customPrefixes: null, separator: '_', idLength: null, idType: null, useCenterPrefix: true });
            expect(filled).toEqual(jasmine.objectContaining({
                prefixType: 'CUSTOM', customPrefixes: [], separator: '_', idLength: 4, idType: 'ALPHANUMERIC', useCenterPrefix: true
            }));
        });
    });
});
