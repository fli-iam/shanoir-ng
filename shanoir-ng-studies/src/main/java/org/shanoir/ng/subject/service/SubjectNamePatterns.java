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

package org.shanoir.ng.subject.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.shanoir.ng.shared.error.FieldError;
import org.shanoir.ng.shared.error.FieldErrorMap;
import org.shanoir.ng.study.model.Study;
import org.shanoir.ng.study.model.SubjectNameConfig;
import org.shanoir.ng.study.model.SubjectNameConfig.IdType;
import org.shanoir.ng.study.model.SubjectNameConfig.PrefixType;
import org.shanoir.ng.studycenter.StudyCenter;

/**
 * Builds the regex that the common name of a new subject must match from the study's
 * SubjectNameConfig, its current name and the current subject name prefixes of its centers:
 * "^PREFIX(SEP(c1|c2))?SEP[0-9]{n}$". When the configuration uses the center index, it is
 * mandatory and must be one of the indexes of the study's centers, as the common name of a subject
 * can't be changed afterwards. The index identifies the center that includes and follows the
 * subject, not the acquisition center of its examinations: the centers without index (e.g. imaging
 * centers only used for acquisitions) are ignored.
 *
 * Regex special characters are escaped like escapeRegExp() of the front-end (subject-name-config.model.ts), and only regex
 * features common to Java and JavaScript are used: the same regex is checked by the
 * front-end and ShanoirUploader.
 */
public final class SubjectNamePatterns {

    /** Field of the study used for the validation errors. */
    public static final String CONFIG_FIELD = "subjectNameConfig";

    public static final int MAX_SEPARATOR_LENGTH = 10;

    public static final int MAX_ID_LENGTH = 20;

    private static final Pattern REGEX_SPECIAL_CHARS = Pattern.compile("[.*+?^${}()|\\[\\]\\\\]");

    private SubjectNamePatterns() { }

    /** The fixed part of a generated name and the length of the identifier to append to it. */
    public record NameBase(String base, int idLength) { }

    /**
     * @return the subject name configuration of the study, or null when it has no pattern
     */
    public static SubjectNameConfig enabledConfig(Study study) {
        if (study == null || study.getExtraDetails() == null) {
            return null;
        }
        SubjectNameConfig config = study.getExtraDetails().getSubjectNameConfig();
        return config != null && config.getPrefixType() != null ? config : null;
    }

    /**
     * @return the regex the common name of a new subject of the study must match, or null
     *         when the study has no pattern or an incomplete configuration
     */
    public static String toRegex(Study study) {
        return toRegex(study, centerPrefixes(study));
    }

    /**
     * Same as toRegex(Study), with only some of the center indexes of the study, e.g. the ones of the
     * centers a user has rights on.
     *
     * @param centerIndexes the center indexes allowed in the name, when the configuration uses them
     */
    public static String toRegex(Study study, List<String> centerIndexes) {
        SubjectNameConfig config = enabledConfig(study);
        if (config == null || !validate(config).isEmpty()) {
            return null;
        }
        List<String> namePrefixes = namePrefixes(config, study);
        if (namePrefixes.isEmpty()) {
            return null;
        }
        String prefixPart = namePrefixes.size() == 1
                ? escape(namePrefixes.get(0))
                : namePrefixes.stream().map(SubjectNamePatterns::escape).collect(Collectors.joining("|", "(", ")"));
        String charClass = config.getIdType() == IdType.NUMERIC ? "[0-9]" : "[A-Za-z0-9]";
        return "^" + prefixPart + centerSegment(config, centerIndexes) + escape(config.getSeparator())
                + charClass + "{" + config.getIdLength() + "}$";
    }

    /**
     * The center index of a name that respects the pattern except for its center index, which is not one
     * of the study's indexes, e.g. "STUDY-99-0001" when the study's indexes are 01 and 02: lets the user be
     * told precisely what is wrong. Same as unknownCenterIndex() of the front-end.
     *
     * @return the unknown center index, or null when the name has no unknown center index
     */
    public static String unknownCenterIndex(Study study, String name) {
        SubjectNameConfig config = enabledConfig(study);
        if (name == null || config == null || !Boolean.TRUE.equals(config.getUseCenterPrefix()) || !validate(config).isEmpty()) {
            return null;
        }
        List<String> namePrefixes = namePrefixes(config, study);
        if (namePrefixes.isEmpty()) {
            return null;
        }
        String separator = escape(config.getSeparator());
        String charClass = config.getIdType() == IdType.NUMERIC ? "[0-9]" : "[A-Za-z0-9]";
        Matcher matcher = Pattern.compile("^(?:" + namePrefixes.stream().map(SubjectNamePatterns::escape).collect(Collectors.joining("|"))
                + ")" + separator + "(.+)" + separator + charClass + "{" + config.getIdLength() + "}$").matcher(name);
        if (!matcher.matches() || centerPrefixes(study).contains(matcher.group(1))) {
            return null;
        }
        return matcher.group(1);
    }

    /**
     * @return true when the common name of the new subjects of the study must contain the index
     *         of their center (StudyCenter.subjectNamePrefix)
     */
    public static boolean usesCenterIndex(Study study) {
        SubjectNameConfig config = enabledConfig(study);
        return config != null && Boolean.TRUE.equals(config.getUseCenterPrefix());
    }

    /**
     * Beginning of a new name for a subject of the given center: first name prefix, center
     * prefix when the pattern uses it, and separators.
     *
     * @param centerPrefix subject name prefix of the subject's center in the study, can be null
     * @return the name base, or null when the study has no pattern or when the pattern requires
     *         a center prefix that the given center doesn't have
     */
    public static NameBase nameBase(Study study, String centerPrefix) {
        SubjectNameConfig config = enabledConfig(study);
        if (config == null || toRegex(study) == null) {
            return null;
        }
        String separator = config.getSeparator();
        StringBuilder base = new StringBuilder(namePrefixes(config, study).get(0));
        if (Boolean.TRUE.equals(config.getUseCenterPrefix())) {
            if (centerPrefix == null || !centerPrefixes(study).contains(centerPrefix)) {
                return null;
            }
            base.append(separator).append(centerPrefix);
        }
        base.append(separator);
        return new NameBase(base.toString(), config.getIdLength());
    }

    /**
     * @return the distinct subject name prefixes of the centers of the study, in the order of its centers
     */
    public static List<String> centerPrefixes(Study study) {
        return study == null ? List.of() : centerPrefixes(study.getStudyCenterList());
    }

    /**
     * @return the distinct subject name prefixes (center indexes) of the given study centers, in their order
     */
    public static List<String> centerPrefixes(List<StudyCenter> studyCenters) {
        if (studyCenters == null) {
            return List.of();
        }
        return studyCenters.stream()
                .map(StudyCenter::getSubjectNamePrefix)
                .filter(prefix -> prefix != null && !prefix.isEmpty())
                .distinct()
                .toList();
    }

    /**
     * Checks the configuration of a study sent by a client, and that at least one of its centers
     * has an index when the configuration uses it: otherwise no name could be given.
     *
     * @return the errors, empty when the configuration is valid or when it disables the pattern
     */
    public static FieldErrorMap validate(Study study) {
        SubjectNameConfig config = study.getExtraDetails() != null ? study.getExtraDetails().getSubjectNameConfig() : null;
        FieldErrorMap errorMap = validate(config);
        if (errorMap.isEmpty() && config != null && config.getPrefixType() != null
                && Boolean.TRUE.equals(config.getUseCenterPrefix())) {
            if (centerPrefixes(study).isEmpty()) {
                errorMap.put(CONFIG_FIELD, List.of(new FieldError("centerIndexRequired",
                        "The subject name pattern uses the center index: at least one center of the study must have one",
                        null)));
            }
        }
        return errorMap;
    }

    /**
     * Checks a configuration sent by a client.
     *
     * @return the errors, empty when the configuration is valid or when it disables the pattern
     */
    public static FieldErrorMap validate(SubjectNameConfig config) {
        FieldErrorMap errorMap = new FieldErrorMap();
        if (config == null || config.getPrefixType() == null) {
            return errorMap;
        }
        List<FieldError> errors = new ArrayList<>();
        String separator = config.getSeparator();
        if (separator == null || separator.isEmpty()) {
            errors.add(new FieldError("required", "The separator of the subject name pattern is required", separator));
        } else if (separator.length() > MAX_SEPARATOR_LENGTH) {
            errors.add(new FieldError("length", "The separator of the subject name pattern can't be longer than "
                    + MAX_SEPARATOR_LENGTH + " characters", separator));
        }
        Integer idLength = config.getIdLength();
        if (idLength == null || idLength < 1 || idLength > MAX_ID_LENGTH) {
            errors.add(new FieldError("range", "The identifier length of the subject name pattern must be between 1 and "
                    + MAX_ID_LENGTH, idLength));
        }
        if (config.getIdType() == null) {
            errors.add(new FieldError("required", "The identifier type of the subject name pattern is required", null));
        }
        if (config.getPrefixType() == PrefixType.CUSTOM && nonBlank(config.getCustomPrefixes()).isEmpty()) {
            errors.add(new FieldError("required", "At least one custom prefix is required for the subject name pattern",
                    config.getCustomPrefixes()));
        }
        if (!errors.isEmpty()) {
            errorMap.put(CONFIG_FIELD, errors);
        }
        return errorMap;
    }

    /** Same characters as escapeRegExp() of the front-end (subject-name-config.model.ts). */
    static String escape(String value) {
        return REGEX_SPECIAL_CHARS.matcher(value).replaceAll(match -> "\\\\" + Matcher.quoteReplacement(match.group()));
    }

    private static List<String> namePrefixes(SubjectNameConfig config, Study study) {
        if (config.getPrefixType() == PrefixType.STUDY_NAME) {
            return study.getName() == null || study.getName().isEmpty() ? List.of() : List.of(study.getName());
        }
        return nonBlank(config.getCustomPrefixes());
    }

    private static List<String> nonBlank(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream().filter(Objects::nonNull).map(String::trim).filter(value -> !value.isEmpty()).toList();
    }

    /** "SEP(c1|c2)", or a segment that never matches without any center index. */
    private static String centerSegment(SubjectNameConfig config, List<String> centerPrefixes) {
        if (!Boolean.TRUE.equals(config.getUseCenterPrefix())) {
            return "";
        }
        if (centerPrefixes == null || centerPrefixes.isEmpty()) {
            return escape(config.getSeparator()) + "(?!)";
        }
        return escape(config.getSeparator())
                + centerPrefixes.stream().map(SubjectNamePatterns::escape).collect(Collectors.joining("|", "(", ")"));
    }

}
