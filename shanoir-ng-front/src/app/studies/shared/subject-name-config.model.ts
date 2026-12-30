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

/** Where the first part of the subject common name comes from. */
export type SubjectNamePrefixType = 'STUDY_NAME' | 'CUSTOM';

/** Characters allowed in the identifier, last part of the subject common name. */
export type SubjectNameIdType = 'NUMERIC' | 'ALPHANUMERIC';

/**
 * Configuration of the common name of the new subjects of a study:
 * PREFIX[SEPARATOR CENTER_INDEX]SEPARATOR IDENTIFIER, e.g. "STUDY-01-0042".
 * Stored by the studies microservice, which builds the regex checked on subject creation
 * (Study.subjectNamePattern) from it with the current study name and center indexes.
 */
export class SubjectNameConfig {
    /** null when the study has no subject name pattern */
    prefixType: SubjectNamePrefixType = null;
    customPrefixes: string[] = [];
    separator: string = '-';
    idLength: number = 4;
    idType: SubjectNameIdType = 'ALPHANUMERIC';
    useCenterPrefix: boolean = false;
}

/**
 * Fills the settings that have no value with the defaults, e.g. for a config saved with only
 * some of its fields, so that the pattern form never shows an empty separator, length or type.
 */
export function withSubjectNameDefaults(config: SubjectNameConfig): SubjectNameConfig {
    const defaults: SubjectNameConfig = new SubjectNameConfig();
    config.customPrefixes ??= defaults.customPrefixes;
    config.separator ||= defaults.separator;
    config.idLength ||= defaults.idLength;
    config.idType ||= defaults.idType;
    config.useCenterPrefix ??= defaults.useCenterPrefix;
    return config;
}

export function isSubjectNamePatternEnabled(config: SubjectNameConfig): boolean {
    return !!config?.prefixType;
}

/** The custom prefixes actually used, without the empty inputs of the form. */
export function nonBlankCustomPrefixes(config: SubjectNameConfig): string[] {
    return (config?.customPrefixes ?? []).map(prefix => prefix?.trim()).filter(prefix => prefix?.length > 0);
}

/** First part of the names: the study name or the first custom prefix, null if there is none yet. */
export function firstNamePrefix(config: SubjectNameConfig, studyName: string): string {
    if (config?.prefixType == 'CUSTOM') return nonBlankCustomPrefixes(config)[0] ?? null;
    return studyName || null;
}

/** The pattern requires the center index: subjects can't be created for a center without index. */
export function usesCenterIndex(config: SubjectNameConfig): boolean {
    return isSubjectNamePatternEnabled(config) && !!config.useCenterPrefix;
}

/** Distinct center indexes (subjectNamePrefix) of the given study centers. */
export function centerIndexes(studyCenterList: { subjectNamePrefix?: string }[]): string[] {
    return Array.from(new Set((studyCenterList ?? [])
        .map(studyCenter => studyCenter.subjectNamePrefix)
        .filter(index => index?.length > 0)));
}

/**
 * The center indexes the user may put in a new subject's common name: the indexes of the study's centers
 * he has rights on (see SubjectService.allowedCenterIndexes() of the studies microservice).
 *
 * @param accessibleCenterIds ids of the study's centers the user can access, e.g. from CenterService.getCentersByStudyId()
 */
export function allowedCenterIndexes(study: SubjectNamePatternStudy, accessibleCenterIds: number[]): string[] {
    return centerIndexes((study?.studyCenterList ?? []).filter(studyCenter => accessibleCenterIds.includes(studyCenter.center?.id)));
}

/**
 * Index to put in the name of a new subject of the given center: the center's own index when the user may
 * use it, else the only index the user may use (e.g. the center is only an acquisition center without index),
 * else null: the user has to choose.
 */
export function centerIndexForNewSubject(study: SubjectNamePatternStudy, centerId: number, allowedIndexes: string[]): string {
    const ownIndex: string = study?.studyCenterList?.find(studyCenter => studyCenter.center?.id == centerId)?.subjectNamePrefix;
    if (ownIndex && allowedIndexes.includes(ownIndex)) return ownIndex;
    return allowedIndexes.length == 1 ? allowedIndexes[0] : null;
}

/**
 * The center index of a name that respects the pattern except for its center index, which is not one of the
 * study's indexes, e.g. "STUDY-99-0001" when the study's indexes are 01 and 02. Lets the user be told precisely
 * what is wrong (same as SubjectNamePatterns.unknownCenterIndex() of the studies microservice).
 *
 * @returns the unknown center index, or null when the name has no unknown center index
 */
export function unknownCenterIndex(study: SubjectNamePatternStudy, name: string): string {
    const config: SubjectNameConfig = study?.subjectNameConfig;
    if (!name || !usesCenterIndex(config)) return null;
    const prefixes: string[] = namePrefixes(study);
    if (!prefixes.length || !config.separator || !config.idLength) return null;
    const separator: string = escapeRegExp(config.separator);
    const match: RegExpMatchArray = name.match(new RegExp('^(?:' + prefixes.map(escapeRegExp).join('|') + ')'
        + separator + '(.+)' + separator + identifierRegex(config) + '$'));
    const centerIndex: string = match?.[1];
    return centerIndex && !centerIndexes(study.studyCenterList).includes(centerIndex) ? centerIndex : null;
}

/** The prefixes the common names start with: the study name or the custom prefixes. */
export function namePrefixes(study: SubjectNamePatternStudy): string[] {
    const config: SubjectNameConfig = study?.subjectNameConfig;
    if (!isSubjectNamePatternEnabled(config)) return [];
    return config.prefixType == 'CUSTOM' ? nonBlankCustomPrefixes(config) : [study.name].filter(prefix => !!prefix);
}

/**
 * Regex of the common names accepted with only the given center indexes, e.g. the ones of the centers the user
 * has rights on. Same as SubjectNamePatterns.toRegex(Study, List) of the studies microservice: without any center
 * index, when the pattern uses it, no name is accepted.
 *
 * @returns null when the study has no subject name pattern
 */
export function subjectNameRegex(study: SubjectNamePatternStudy, indexes: string[]): RegExp {
    const config: SubjectNameConfig = study?.subjectNameConfig;
    const prefixes: string[] = namePrefixes(study);
    if (!prefixes.length || !config.separator || !config.idLength) return null;
    const separator: string = escapeRegExp(config.separator);
    const prefixPart: string = prefixes.length == 1 ? escapeRegExp(prefixes[0]) : '(' + prefixes.map(escapeRegExp).join('|') + ')';
    let centerPart: string = '';
    if (config.useCenterPrefix) {
        centerPart = separator + (indexes?.length ? '(' + indexes.map(escapeRegExp).join('|') + ')' : '(?!)');
    }
    return new RegExp('^' + prefixPart + centerPart + separator + identifierRegex(config) + '$');
}

/**
 * Examples of common names: one per prefix and per given center index (when the pattern uses it),
 * with the first identifier, e.g. "STUDY-01-0001".
 *
 * @param indexes center indexes to use in the examples: none gives no example when the pattern uses the center index
 */
export function subjectNameExamples(study: SubjectNamePatternStudy, indexes: string[]): string[] {
    const config: SubjectNameConfig = study?.subjectNameConfig;
    const prefixes: string[] = namePrefixes(study);
    if (!prefixes.length) return [];
    const centerParts: string[] = config.useCenterPrefix ? (indexes ?? []).map(index => index + config.separator) : [''];
    const identifier: string = '1'.padStart(config.idLength, '0');
    return prefixes.flatMap(prefix => centerParts.map(centerPart => prefix + config.separator + centerPart + identifier));
}

function identifierRegex(config: SubjectNameConfig): string {
    return (config.idType == 'NUMERIC' ? '[0-9]' : '[A-Za-z0-9]') + '{' + config.idLength + '}';
}

/** Same characters as SubjectNamePatterns.escape() of the studies microservice. */
function escapeRegExp(value: string): string {
    return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/** The study fields used to build subject names (structural, to not import Study here). */
export interface SubjectNamePatternStudy {
    name: string;
    subjectNameConfig: SubjectNameConfig;
    studyCenterList?: { center?: { id?: number }, subjectNamePrefix?: string }[];
}

/**
 * Beginning of the common name of a new subject, to prefill it: first prefix, center index
 * when the pattern uses it and the given center has one, and separators, e.g. "STUDY-01-".
 * Same rule as SubjectNamePatterns.nameBase() of the studies microservice.
 *
 * @param centerIndex index of the subject's center in the study, if known
 * @returns null when the study has no subject name pattern
 */
export function subjectNamePrefill(study: SubjectNamePatternStudy, centerIndex?: string): string {
    const config: SubjectNameConfig = study?.subjectNameConfig;
    if (!isSubjectNamePatternEnabled(config)) return null;
    const prefix: string = firstNamePrefix(config, study.name);
    if (!prefix) return null;
    const centerIndexes: string[] = (study.studyCenterList ?? [])
        .map(studyCenter => studyCenter.subjectNamePrefix)
        .filter(index => index?.length > 0);
    const withCenterIndex: boolean = config.useCenterPrefix && !!centerIndex && centerIndexes.includes(centerIndex);
    return prefix + config.separator + (withCenterIndex ? centerIndex + config.separator : '');
}
