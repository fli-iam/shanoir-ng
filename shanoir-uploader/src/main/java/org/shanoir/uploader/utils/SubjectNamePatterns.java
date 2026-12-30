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

package org.shanoir.uploader.utils;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;

import org.shanoir.uploader.model.rest.Study;
import org.shanoir.uploader.model.rest.StudyCenter;
import org.shanoir.uploader.model.rest.SubjectNameConfig;

/**
 * Checks the common name typed by the user for a new subject against the subject name pattern of
 * the study, before the import starts, with the same rules and messages as the studies microservice
 * (SubjectNamePatterns and SubjectServiceImpl.checkSubjectNamePattern()), which checks it again:
 * - the name must match the regex built by the server (Study.subjectNamePattern);
 * - when the pattern uses the center index, it must be the index of a center of the study the user
 *   has rights on. The index identifies the center that follows the subject, not always the
 *   acquisition center: the centers without index are ignored.
 * The configuration (Study.subjectNameConfig) gives precise messages, e.g. for an unknown center index.
 */
public final class SubjectNamePatterns {

    private static final Pattern REGEX_SPECIAL_CHARS = Pattern.compile("[.*+?^${}()|\\[\\]\\\\]");

    private SubjectNamePatterns() { }

    /**
     * @return the subject name configuration of the study, or null when it has none (no pattern, or
     *         a server older than the configuration: only the regex is checked then)
     */
    public static SubjectNameConfig enabledConfig(Study study) {
        SubjectNameConfig config = study == null ? null : study.getSubjectNameConfig();
        return config != null && config.getPrefixType() != null ? config : null;
    }

    public static boolean usesCenterIndex(Study study) {
        SubjectNameConfig config = enabledConfig(study);
        return config != null && Boolean.TRUE.equals(config.getUseCenterPrefix());
    }

    /**
     * @return the distinct center indexes (StudyCenter.subjectNamePrefix) of the given study centers
     */
    public static List<String> centerIndexes(List<StudyCenter> studyCenters) {
        if (studyCenters == null) {
            return List.of();
        }
        return studyCenters.stream()
                .map(StudyCenter::getSubjectNamePrefix)
                .filter(index -> index != null && !index.isEmpty())
                .distinct()
                .toList();
    }

    /**
     * @param accessibleCenterIds ids of the study's centers the user has rights on (all of them for an
     *                            admin or a member without center restriction)
     * @return the center indexes the user may put in the name of a new subject
     */
    public static List<String> allowedCenterIndexes(Study study, Collection<Long> accessibleCenterIds) {
        if (study == null || study.getStudyCenterList() == null) {
            return List.of();
        }
        return centerIndexes(study.getStudyCenterList().stream()
                .filter(studyCenter -> studyCenter.getCenter() != null && accessibleCenterIds.contains(studyCenter.getCenter().getId()))
                .toList());
    }

    /**
     * Same regex as the server builds, with only the given center indexes.
     *
     * @return the regex, or null when the study has no complete configuration
     */
    public static String toRegex(Study study, List<String> centerIndexes) {
        SubjectNameConfig config = enabledConfig(study);
        List<String> namePrefixes = namePrefixes(config, study);
        if (config == null || namePrefixes.isEmpty() || config.getSeparator() == null || config.getSeparator().isEmpty()
                || config.getIdLength() == null || config.getIdLength() < 1) {
            return null;
        }
        String separator = escape(config.getSeparator());
        String prefixPart = namePrefixes.size() == 1
                ? escape(namePrefixes.get(0))
                : namePrefixes.stream().map(SubjectNamePatterns::escape).collect(Collectors.joining("|", "(", ")"));
        String centerSegment = "";
        if (Boolean.TRUE.equals(config.getUseCenterPrefix())) {
            centerSegment = separator + (centerIndexes == null || centerIndexes.isEmpty() ? "(?!)"
                    : centerIndexes.stream().map(SubjectNamePatterns::escape).collect(Collectors.joining("|", "(", ")")));
        }
        return "^" + prefixPart + centerSegment + separator + charClass(config) + "{" + config.getIdLength() + "}$";
    }

    /**
     * @return the center index of a name that respects the pattern except for its center index, which is
     *         not one of the study's indexes (e.g. "STUDY-99-0001"), or null
     */
    public static String unknownCenterIndex(Study study, String name) {
        SubjectNameConfig config = enabledConfig(study);
        List<String> namePrefixes = namePrefixes(config, study);
        if (name == null || !usesCenterIndex(study) || namePrefixes.isEmpty() || config.getSeparator() == null
                || config.getSeparator().isEmpty() || config.getIdLength() == null) {
            return null;
        }
        String separator = escape(config.getSeparator());
        Matcher matcher = Pattern.compile("^(?:" + namePrefixes.stream().map(SubjectNamePatterns::escape).collect(Collectors.joining("|"))
                + ")" + separator + "(.+)" + separator + charClass(config) + "{" + config.getIdLength() + "}$").matcher(name);
        if (!matcher.matches() || centerIndexes(study.getStudyCenterList()).contains(matcher.group(1))) {
            return null;
        }
        return matcher.group(1);
    }

    /**
     * Examples of names for the user, one per name prefix and center index, e.g. "STUDY-01-0001".
     *
     * @param centerIndexes the center indexes to use, when the pattern uses them
     */
    public static List<String> examples(Study study, List<String> centerIndexes) {
        SubjectNameConfig config = enabledConfig(study);
        if (toRegex(study, centerIndexes) == null) {
            return List.of();
        }
        String identifier = "0".repeat(config.getIdLength() - 1) + "1";
        List<String> centerParts = Boolean.TRUE.equals(config.getUseCenterPrefix())
                ? centerIndexes.stream().map(index -> index + config.getSeparator()).toList()
                : List.of("");
        return namePrefixes(config, study).stream()
                .flatMap(prefix -> centerParts.stream().map(centerPart -> prefix + config.getSeparator() + centerPart + identifier))
                .toList();
    }

    /**
     * Checks the common name of a new subject.
     *
     * @param accessibleCenterIds ids of the study's centers the user has rights on, null when unknown
     *                            (the rights are then only checked by the server)
     * @return the message to show to the user, or null when the name is valid
     */
    public static String checkName(Study study, String name, Collection<Long> accessibleCenterIds) {
        String pattern = study == null ? null : study.getSubjectNamePattern();
        if (pattern == null || pattern.isEmpty()) {
            return null;
        }
        if (name == null || !matches(name, pattern)) {
            String unknownCenterIndex = unknownCenterIndex(study, name);
            if (unknownCenterIndex != null) {
                return "The center index \"" + unknownCenterIndex + "\" of the subject common name \"" + name
                        + "\" does not exist in this study. Existing center indexes: "
                        + String.join(", ", centerIndexes(study.getStudyCenterList())) + ".";
            }
            List<String> examples = examples(study, centerIndexes(study.getStudyCenterList()));
            return "The subject common name \"" + name + "\" does not match the pattern required by this study"
                    + (examples.isEmpty() ? "." : ", e.g. " + String.join(", ", examples) + ".");
        }
        if (usesCenterIndex(study) && accessibleCenterIds != null) {
            List<String> allowedIndexes = allowedCenterIndexes(study, accessibleCenterIds);
            String allowedRegex = toRegex(study, allowedIndexes);
            if (allowedRegex != null && !matches(name, allowedRegex)) {
                return allowedIndexes.isEmpty()
                        ? "None of the centers you have rights on in this study has an index for the subject common names."
                            + " Please ask an administrator of the study to set it."
                        : "You may only create subjects for the centers you have rights on: the common name must include"
                            + " the index of one of them (" + String.join(", ", allowedIndexes) + ").";
            }
        }
        return null;
    }

    private static boolean matches(String name, String regex) {
        try {
            return name.matches(regex);
        } catch (PatternSyntaxException e) {
            return true; // unusable pattern: the server decides
        }
    }

    private static List<String> namePrefixes(SubjectNameConfig config, Study study) {
        if (config == null) {
            return List.of();
        }
        if ("STUDY_NAME".equals(config.getPrefixType())) {
            return study.getName() == null || study.getName().isEmpty() ? List.of() : List.of(study.getName());
        }
        if (config.getCustomPrefixes() == null) {
            return List.of();
        }
        return config.getCustomPrefixes().stream().filter(Objects::nonNull).map(String::trim).filter(prefix -> !prefix.isEmpty()).toList();
    }

    private static String charClass(SubjectNameConfig config) {
        return "NUMERIC".equals(config.getIdType()) ? "[0-9]" : "[A-Za-z0-9]";
    }

    /** Same characters as the server's SubjectNamePatterns.escape(). */
    static String escape(String value) {
        return REGEX_SPECIAL_CHARS.matcher(value).replaceAll(match -> "\\\\" + Matcher.quoteReplacement(match.group()));
    }
}
