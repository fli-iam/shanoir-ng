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

package org.shanoir.ng.email;

import java.io.UnsupportedEncodingException;
import java.net.URL;
import java.net.URLEncoder;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;

import org.shanoir.ng.accessrequest.model.AccessRequest;
import org.shanoir.ng.email.model.EmailEntityLink;
import org.shanoir.ng.shared.configuration.RabbitMQConfiguration;
import org.shanoir.ng.shared.core.model.IdName;
import org.shanoir.ng.shared.email.DuaDraftWrapper;
import org.shanoir.ng.shared.email.EmailDatasetImportFailed;
import org.shanoir.ng.shared.email.EmailDatasetsCopied;
import org.shanoir.ng.shared.email.EmailDatasetsImported;
import org.shanoir.ng.shared.email.EmailExtraDataAdded;
import org.shanoir.ng.shared.email.EmailStudy;
import org.shanoir.ng.shared.email.EmailStudyUsersAdded;
import org.shanoir.ng.shared.email.StudyInvitationEmail;
import org.shanoir.ng.user.model.User;
import org.shanoir.ng.user.repository.UserRepository;
import org.shanoir.ng.utils.KeycloakUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.mail.javamail.MimeMessagePreparator;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.util.HtmlUtils;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;

/**
 * Implementation of email service.
 *
 * @author msimon, mkain
 *
 */
@Service
public class EmailServiceImpl implements EmailService {

    private static final String STUDY_USERS = "studyUsers";

    private static final String CONTENT = "content";

    private static final String EMAIL = "email";

    private static final String EXPIRATION_DATE = "expirationDate";

    private static final String LASTNAME = "lastname";

    private static final String FIRSTNAME = "firstname";

    private static final String USERNAME = "username";

    private static final String SERVER_ADDRESS = "serverAddress";

    private static final String SERVER_ADDRESS_PUBLIC = "serverAddressPublic";

    private static final String SERVER_HOME_PAGE_ADDRESS = "serverHomePageAddress";

    private static final String STUDY_NAME = "studyName";

    private static final String STUDY_ADDRESS = "studyAddress";

    private static final String EXTENSION_REQUEST_ADDRESS = "extensionRequestAddress";

    private static final String EXTENSION_DATE = "extensionDate";

    private static final String SUBJECT = "subject";

    private static final String EXAMINATION = "examination";

    private static final String FAILURE_MESSAGE = "failureMessage";

    private static final String EXAM_DATE = "exam_date";

    private static final String STUDY_CARD = "study_card";

    private static final String QUALITY_CARDS = "quality_cards";

    private static final String SERIES = "series";

    private static final String ACQUISITION = "acquisition";

    private static final String FILE_NAMES = "fileNames";

    private static final String DATASET_COUNT = "datasetCount";

    private static final String EXAMINATIONS = "examinations";

    private static final String MORE_EXAMINATIONS = "moreExaminations";

    private static final String MOTIVATION = "motivation";

    private static final String STUDYCARD_URL = "studyCardUrl";

    private static final String LINK = "link";

    private static final Logger LOG = LoggerFactory.getLogger(EmailServiceImpl.class);

    @Autowired
    private JavaMailSender mailSender;

    @Autowired
    private TemplateEngine templateEngine;

    @Autowired
    private UserRepository userRepository;

    @Value("${server.notification.email}")
    private String notificationEmail;

    @Value("${server.notification.name}")
    private String noticationName;

    @Value("${front.server.address}")
    private String shanoirServerAddress;

    @Value("${shanoir.instance.name:}")
    private String instanceName;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("MMM d yyyy");

    /**
     * Every email announces the instance it comes from, so that a user or an
     * administrator working with several Shanoir servers knows which one wrote
     * to them. The instance is named as its owner chose in
     * SHANOIR_INSTANCE_NAME, simply "Shanoir" when no name was chosen.
     *
     * @param subject
     *            the subject of the email, without any instance marker.
     * @return the subject to send.
     */
    private String subject(final String subject) {
        final String instance = instanceName == null || instanceName.isBlank()
                ? "Shanoir"
                : instanceName;
        return "[" + instance + "] " + subject;
    }

    private void setFromAdministrator(MimeMessageHelper messageHelper)
            throws UnsupportedEncodingException, MessagingException {
        messageHelper.setFrom(new InternetAddress(notificationEmail, noticationName));
    }

    private void setFromUser(MimeMessageHelper messageHelper, User user)
            throws UnsupportedEncodingException, MessagingException {
        String host = "shanoir";
        try {
            host = new URL(shanoirServerAddress).getHost();
        } catch (Exception e) {
        }
        // Note: we put the user email in 'Reply-To' instead of 'From' to avoid
        // sending emails with a source address in a foreign domain
        messageHelper.setFrom(new InternetAddress(
                notificationEmail,
                String.format("%s %s (via %s)", user.getFirstName(), user.getLastName(), host)));
        messageHelper.setReplyTo(user.getEmail());
    }

    @Override
    public void notifyAccountWillExpire(User user) {
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject(subject("Account Expiration"));
            final Map<String, Object> variables = new HashMap<>();
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            variables.put(EXPIRATION_DATE, FORMATTER.format(user.getExpirationDate()));
            final String content = build("notifyAccountWillExpire", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    @Override
    public void notifyStudyUserWillExpire(IdName study, User user, LocalDate expiration) throws MailException {
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject("Shanoir Study Access Expiration");
            final Map<String, Object> variables = new HashMap<>();
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            variables.put(EXTENSION_REQUEST_ADDRESS, shanoirServerAddress + "study/list?id=" + study.getId() + "&requestExtension=" + study.getId());
            variables.put(EXPIRATION_DATE, FORMATTER.format(expiration));
            variables.put(STUDY_NAME, study.getName());
            final String content = build("notifyStudyUserWillExpire", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    @Override
    public void notifyAdminStudyEvent(EmailStudy email) {
        User user = userRepository.findById(email.getUserId()).orElse(null);
        final List<String> adminEmails = userRepository.findAdminEmails();
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(adminEmails.toArray(new String[0]));
            messageHelper.setSubject(subject(String.format("Study draft %s: %s", email.getAction(), email.getStudyName())));

            final Map<String, Object> variables = buildStudyEmailVariables(user, email, shanoirServerAddress);
            final String content = build("notifyAdminDraftStudy", variables);
            LOG.info(content);
            messageHelper.setText(content, true);
        };
        LOG.info("Sending study-draft mail to {} for study {}", adminEmails.toArray(new String[0]), email.getStudyId());
        mailSender.send(messagePreparator);
    }

    @Override
    public void notifyStudyMembersStudyApproval(EmailStudy email) {
        final List<User> studyMembers = (List<User>) userRepository.findByIdIn(email.getStudyUsers());
        if (!CollectionUtils.isEmpty(studyMembers)) {
            for (User studyMember : studyMembers) {
                MimeMessagePreparator messagePreparator = mimeMessage -> {
                    final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
                    this.setFromAdministrator(messageHelper);
                    messageHelper.setTo(studyMember.getEmail());
                    messageHelper.setSubject(subject(String.format("Study draft approved: %s", email.getStudyName())));
                    final Map<String, Object> variables = new HashMap<>();
                    variables.put(FIRSTNAME, studyMember.getFirstName());
                    variables.put(LASTNAME, studyMember.getLastName());
                    variables.put(STUDY_NAME, email.getStudyName());
                    variables.put(SERVER_ADDRESS, shanoirServerAddress + "study/details/" + email.getStudyId());
                    final String content = build("notifyStudyMembersStudyApproval", variables);
                    LOG.info(content);
                    messageHelper.setText(content, true);
                };
                LOG.info("Sending study approval mail to {} for study {}", studyMember.getEmail(), email.getStudyId());
                mailSender.send(messagePreparator);
            }
        }
    }

    @Override
    public void notifyAdminAccountExtensionRequest(User user) {
        // Get admins emails
        final List<String> adminEmails = userRepository.findAdminEmails();
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(adminEmails.toArray(new String[0]));
            messageHelper.setSubject(subject("User account extension request"));
            final Map<String, Object> variables = new HashMap<>();
            variables.put("user", user);
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            final String content = build("notifyAdminAccountExtensionRequest", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    /**
    * Send a mail to the user when their access request extension is granted
    */
    @Override
    public void notifyUserAccessRequestExtensionGranted(User user, IdName study, LocalDate extensionDate) {
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject("Shanoir Account Extension Granted");
            final Map<String, Object> variables = new HashMap<>();
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            variables.put(STUDY_NAME, study.getName());
            variables.put(STUDY_ADDRESS, shanoirServerAddress + "study/details/" + study.getId());
            variables.put(EXTENSION_DATE, extensionDate.format(DateTimeFormatter.ofPattern("dd MMMM yyyy")));
            final String content = build("notifyUserAccessRequestExtensionGranted", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    /**
    * Send a mail to the study admins when a user access request extension is granted
    */
    @Override
    public void notifyAdminsAccessRequestExtensionGranted(User user, IdName study, LocalDate extensionDate) {
        final List<String> adminEmails = userRepository.findAdminEmails();
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(adminEmails.toArray(new String[0]));
            messageHelper.setSubject("Shanoir Account Extension Granted");
            final Map<String, Object> variables = new HashMap<>();
            variables.put(STUDY_NAME, study.getName());
            variables.put(STUDY_ADDRESS, shanoirServerAddress + "study/details/" + study.getId());
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put(EXTENSION_DATE, extensionDate.format(DateTimeFormatter.ofPattern("dd MMMM yyyy")));
            final String content = build("notifyAdminsAccessRequestExtensionGranted", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    @Override
    public void notifyUserAccessRequestExtensionRefused(User user, IdName study) {
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject("Shanoir Account Extension Refused");
            final Map<String, Object> variables = new HashMap<>();
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            variables.put(STUDY_NAME, study.getName());
            final String content = build("notifyUserAccessRequestExtensionRefused", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    @Override
    public void notifyAdminsAccessRequestExtensionRequest(IdName user, IdName study, LocalDate extensionDate) {
        final List<String> adminEmails = userRepository.findAdminEmails();
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(adminEmails.toArray(new String[0]));
            messageHelper.setSubject("Shanoir Account Extension Request");
            final Map<String, Object> variables = new HashMap<>();
            variables.put(STUDY_NAME, study.getName());
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            variables.put(FIRSTNAME, user.getName());
            variables.put(EXTENSION_DATE, extensionDate.format(DateTimeFormatter.ofPattern("dd MMMM yyyy")));
            final String content = build("notifyAdminsAccessRequestExtensionRequest", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    @Override
    public void notifyAccountRequestAccepted(final User user) {
        notifyUserAccountRequestAccepted(user);
        notifyAdminAccountRequestAccepted(user);
    }

    @Override
    public void notifyAccountRequestDenied(final User user) {
        notifyUserAccountRequestDenied(user);
        notifyAdminAccountRequestDenied(user);
    }

    @Override
    public void notifyExtensionRequestAccepted(final User user) {
        notifyUserExtensionRequestAccepted(user);
        notifyAdminExtensionRequestAccepted(user);
    }

    @Override
    public void notifyExtensionRequestDenied(final User user) {
        notifyUserExtensionRequestDenied(user);
        notifyAdminExtensionRequestDenied(user);
    }

    @Override
    public void notifyCreateUser(final User user, final String password) {
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject(subject("Account Creation"));
            final Map<String, Object> variables = new HashMap<>();
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            variables.put("password", password);
            variables.put("username", user.getUsername());
            final String content = build("notifyCreateUser", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    @Override
    public void notifyCreateAccountRequest(final User user, final String password) {
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject(subject("Account Creation"));
            final Map<String, Object> variables = new HashMap<>();
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put("password", password);
            variables.put("username", user.getUsername());
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            final String content = build("notifyCreateAccountRequest", variables);
            messageHelper.setText(content, true);
        };
        LOG.info("User asked for an account: {}", user.getUsername());
        mailSender.send(messagePreparator);
    }

    @Override
    public void notifyUserResetPassword(final User user, final String password) {
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject(subject("Réinitialisation du mot de passe"));
            final Map<String, Object> variables = new HashMap<>();
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put("newPassword", password);
            final String content = build("notifyUserResetPassword", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    private String build(final String templateFile, final Map<String, Object> variables) {
        final Context context = new Context();
        if (variables != null) {
            for (final Entry<String, Object> entry : variables.entrySet()) {
                context.setVariable(entry.getKey(), entry.getValue());
            }
        }
        return templateEngine.process(templateFile, context);
    }

    private void notifyAdminAccountRequestAccepted(final User user) {
        // Get admins emails
        final List<String> adminEmails = userRepository.findAdminEmails();
        User userAdmin = userRepository.findById(KeycloakUtil.getTokenUserId()).orElse(null);
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(adminEmails.toArray(new String[0]));
            messageHelper.setSubject(subject("User account request granted"));
            final Map<String, Object> variables = new HashMap<>();
            if (userAdmin != null) {
                variables.put("adminName", userAdmin.getUsername());
            }
            variables.put("user", user);
            final String content = build("notifyAdminAccountRequestAccepted", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    private void notifyAdminAccountRequestDenied(final User user) {
        // Get admins emails
        final List<String> adminEmails = userRepository.findAdminEmails();
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(adminEmails.toArray(new String[0]));
            messageHelper.setSubject(subject("User account request DENIED"));
            final Map<String, Object> variables = new HashMap<>();
            variables.put("user", user);
            final String content = build("notifyAdminAccountRequestDenied", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    private void notifyAdminExtensionRequestAccepted(final User user) {
        // Get admins emails
        final List<String> adminEmails = userRepository.findAdminEmails();
        User userAdmin = userRepository.findById(KeycloakUtil.getTokenUserId()).orElse(null);
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(adminEmails.toArray(new String[0]));
            messageHelper.setSubject(subject("User account request granted"));
            final Map<String, Object> variables = new HashMap<>();
            variables.put("user", user);
            if (userAdmin != null) {
                variables.put("adminName", userAdmin.getUsername());
            }
            final String content = build("notifyAdminExtensionRequestAccepted", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    private void notifyAdminExtensionRequestDenied(final User user) {
        // Get admins emails
        final List<String> adminEmails = userRepository.findAdminEmails();
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(adminEmails.toArray(new String[0]));
            messageHelper.setSubject(subject("User account request DENIED"));
            final Map<String, Object> variables = new HashMap<>();
            variables.put("user", user);
            final String content = build("notifyAdminExtensionRequestDenied", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    private void notifyUserAccountRequestAccepted(final User user) {
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject(subject("Granted: Your account has been activated"));
            final Map<String, Object> variables = new HashMap<>();
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            final String content = build("notifyUserAccountRequestAccepted", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    private void notifyUserAccountRequestDenied(final User user) {
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject(subject("DENIED: Your account request has been denied"));
            final Map<String, Object> variables = new HashMap<>();
            variables.put("administratorEmail", notificationEmail);
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            final String content = build("notifyUserAccountRequestDenied", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    private void notifyUserExtensionRequestAccepted(final User user) {
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject(subject("Granted: Your account extension has been extended"));
            final Map<String, Object> variables = new HashMap<>();
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            variables.put(EXPIRATION_DATE, FORMATTER.format(user.getExpirationDate()));
            final String content = build("notifyUserExtensionRequestAccepted", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    private void notifyUserExtensionRequestDenied(final User user) {
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject(subject("DENIED: Your account extension request has been denied"));
            final Map<String, Object> variables = new HashMap<>();
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            variables.put(EXPIRATION_DATE, FORMATTER.format(user.getExpirationDate()));
            final String content = build("notifyUserExtensionRequestDenied", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    @Override
    public void notifyStudyManagerDataImported(EmailDatasetsImported generatedMail) {
        // Find user that imported
        User u = userRepository.findById(generatedMail.getUserId()).orElse(null);

        // Get the list of recipients
        List<User> admins = (List<User>) this.userRepository.findAllById(generatedMail.getRecipients());

        List<EmailEntityLink> datasetLinks = new ArrayList<>();
        for (Entry<Long, String> dataset :  generatedMail.getDatasets().entrySet()) {
            EmailEntityLink detail = new EmailEntityLink();
            detail.setName(dataset.getValue());
            detail.setUrl(this.shanoirServerAddress + "dataset/details/" + dataset.getKey());
            datasetLinks.add(detail);
        }

        EmailEntityLink examDetail = new EmailEntityLink();
        examDetail.setName(generatedMail.getExaminationId());
        examDetail.setUrl(shanoirServerAddress + "examination/details/" + generatedMail.getExaminationId());

        for (User admin : admins) {
            MimeMessagePreparator messagePreparator = mimeMessage -> {
                final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
                this.setFromAdministrator(messageHelper);
                messageHelper.setTo(admin.getEmail());
                messageHelper.setSubject(subject("Data imported to " + generatedMail.getStudyName()));
                final Map<String, Object> variables = new HashMap<>();
                variables.put(LASTNAME, admin.getLastName());
                variables.put(FIRSTNAME, admin.getFirstName());
                variables.put(USERNAME, u.getUsername());
                variables.put(STUDY_NAME, generatedMail.getStudyName());
                variables.put(SUBJECT, generatedMail.getSubjectName());
                variables.put(SERIES, datasetLinks);
                variables.put(EXAMINATION, examDetail);
                variables.put(EXAM_DATE, generatedMail.getExamDate());
                variables.put(STUDY_CARD, generatedMail.getStudyCard());
                variables.put(QUALITY_CARDS, generatedMail.getQualityCards());
                variables.put(SERVER_ADDRESS, shanoirServerAddress);
                final String content = build("notifyStudyAdminDataImported", variables);
                LOG.info(content);
                messageHelper.setText(content, true);
            };
            // Send the message
            LOG.info("Sending import mail to {} for study {}", admin.getUsername(), generatedMail.getStudyId());
            mailSender.send(messagePreparator);
        }
    }

    @Override
    public void notifyStudyMembersDatasetsCopied(EmailDatasetsCopied generatedMail) {
        // Find user that copied the datasets
        User u = userRepository.findById(generatedMail.getUserId()).orElse(null);
        String username = u != null ? u.getUsername() : "unknown";

        // Get the list of recipients
        List<User> recipients = (List<User>) this.userRepository.findAllById(generatedMail.getRecipients());

        List<EmailEntityLink> examinationLinks = new ArrayList<>();
        if (generatedMail.getExaminations() != null) {
            for (Entry<Long, String> examination : generatedMail.getExaminations().entrySet()) {
                EmailEntityLink emailLink = new EmailEntityLink();
                emailLink.setName(examination.getValue());
                emailLink.setUrl(shanoirServerAddress + "examination/details/" + examination.getKey());
                examinationLinks.add(emailLink);
            }
        }
        int moreExaminations = Math.max(0, generatedMail.getTotalExaminations() - examinationLinks.size());

        for (User recipient : recipients) {
            MimeMessagePreparator messagePreparator = mimeMessage -> {
                final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
                this.setFromAdministrator(messageHelper);
                messageHelper.setTo(recipient.getEmail());
                messageHelper.setSubject(subject("New datasets copied to " + generatedMail.getStudyName()));
                final Map<String, Object> variables = new HashMap<>();
                variables.put(LASTNAME, recipient.getLastName());
                variables.put(FIRSTNAME, recipient.getFirstName());
                variables.put(USERNAME, username);
                variables.put(STUDY_NAME, generatedMail.getStudyName());
                variables.put(STUDY_ADDRESS, shanoirServerAddress + "study/details/" + generatedMail.getStudyId());
                variables.put(DATASET_COUNT, generatedMail.getCopiedDatasetCount());
                variables.put(EXAMINATIONS, examinationLinks);
                variables.put(MORE_EXAMINATIONS, moreExaminations);
                variables.put(SERVER_ADDRESS, shanoirServerAddress);
                final String content = build("notifyStudyMembersDatasetsCopied", variables);
                messageHelper.setText(content, true);
            };
            // Send the message
            LOG.info("Sending datasets copied mail to {} for study {}", recipient.getUsername(), generatedMail.getStudyId());
            mailSender.send(messagePreparator);
        }
    }

    @Override
    public void notifyStudyMembersExtraDataAdded(EmailExtraDataAdded generatedMail) {
        // Find user that added the files
        User u = userRepository.findById(generatedMail.getUserId()).orElse(null);
        String username = u != null ? u.getUsername() : "unknown";

        // Get the list of recipients
        List<User> recipients = (List<User>) this.userRepository.findAllById(generatedMail.getRecipients());

        EmailEntityLink examDetail = new EmailEntityLink();
        examDetail.setName(generatedMail.getExaminationId());
        examDetail.setUrl(shanoirServerAddress + "examination/details/" + generatedMail.getExaminationId());

        EmailEntityLink acquisitionDetail = new EmailEntityLink();
        if (generatedMail.getDatasetAcquisitionId() != null) {
            acquisitionDetail.setName(generatedMail.getDatasetAcquisitionId());
            acquisitionDetail.setUrl(shanoirServerAddress + "dataset-acquisition/details/" + generatedMail.getDatasetAcquisitionId());
        }

        for (User recipient : recipients) {
            MimeMessagePreparator messagePreparator = mimeMessage -> {
                final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
                this.setFromAdministrator(messageHelper);
                messageHelper.setTo(recipient.getEmail());
                messageHelper.setSubject(subject("New extra data added to " + generatedMail.getStudyName()));
                final Map<String, Object> variables = new HashMap<>();
                variables.put(LASTNAME, recipient.getLastName());
                variables.put(FIRSTNAME, recipient.getFirstName());
                variables.put(USERNAME, username);
                variables.put(STUDY_NAME, generatedMail.getStudyName());
                variables.put(SUBJECT, generatedMail.getSubjectName());
                variables.put(EXAMINATION, examDetail);
                variables.put(EXAM_DATE, generatedMail.getExamDate());
                variables.put(ACQUISITION, acquisitionDetail);
                variables.put(FILE_NAMES, generatedMail.getFileNames());
                variables.put(SERVER_ADDRESS, shanoirServerAddress);
                final String content = build("notifyStudyMembersExtraDataAdded", variables);
                messageHelper.setText(content, true);
            };
            // Send the message
            LOG.info("Sending extra data mail to {} for study {}", recipient.getUsername(), generatedMail.getStudyId());
            mailSender.send(messagePreparator);
        }
    }

    @Override
    public void notifyStudyManagerImportFailure(EmailDatasetImportFailed generatedMail) {
        // Find user that imported
        User u = userRepository.findById(generatedMail.getUserId()).orElse(null);

        // Get the list of recipients
        List<User> admins = (List<User>) this.userRepository.findAllById(generatedMail.getRecipients());

        EmailEntityLink examDetail = new EmailEntityLink();
        examDetail.setName(generatedMail.getExaminationId());
        examDetail.setUrl(shanoirServerAddress + "examination/details/" + generatedMail.getExaminationId());

        String studyCardUrl = shanoirServerAddress + "study-card/details/" + generatedMail.getStudyCardId();

        for (User admin : admins) {
            MimeMessagePreparator messagePreparator = mimeMessage -> {
                final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
                this.setFromAdministrator(messageHelper);
                messageHelper.setTo(admin.getEmail());
                messageHelper.setSubject(subject("Import failure for " + generatedMail.getStudyName()));
                final Map<String, Object> variables = new HashMap<>();
                variables.put(LASTNAME, admin.getLastName());
                variables.put(FIRSTNAME, admin.getFirstName());
                variables.put(USERNAME, u.getUsername());
                variables.put(STUDY_NAME, generatedMail.getStudyName());
                variables.put(SUBJECT, generatedMail.getSubjectName());
                variables.put(EXAMINATION, examDetail);
                variables.put(FAILURE_MESSAGE, generatedMail.getErrorMessage());
                variables.put(SERVER_ADDRESS, shanoirServerAddress);
                variables.put(STUDYCARD_URL, studyCardUrl);
                final String content = build("notifyStudyAdminImportFailed", variables);
                LOG.info(content);
                messageHelper.setText(content, true);
            };
            // Send the message
            LOG.info("Sending FAIL import mail to {} for study {}", admin.getUsername(), generatedMail.getStudyId());
            mailSender.send(messagePreparator);
        }
    }

    public void notifyStudyManagerStudyUsersAdded(EmailStudyUsersAdded email) {
        // Find user that edited the study
        // We may come from challenge, the user then does not exists.
        User user = userRepository.findById(email.getUserId()).orElse(null);

        List<User> newStudyUsers = this.userRepository.findByIdIn(email.getStudyUsers());

        if (!CollectionUtils.isEmpty(email.getRecipients())) {
            // Get the list of recipients
            List<User> studyAdmins = (List<User>) this.userRepository.findAllById(email.getRecipients());

            for (User studyAdmin : studyAdmins) {
                MimeMessagePreparator messagePreparator = mimeMessage -> {
                    final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
                    this.setFromAdministrator(messageHelper);
                    messageHelper.setCc(user != null ? user.getEmail() : notificationEmail);
                    messageHelper.setTo(studyAdmin.getEmail());
                    messageHelper.setSubject(subject("Member(s) added to " + email.getStudyName()));
                    final Map<String, Object> variables = new HashMap<>();
                    variables.put(FIRSTNAME, studyAdmin.getFirstName());
                    variables.put(LASTNAME, studyAdmin.getLastName());
                    variables.put(EMAIL, user != null ? user.getEmail() : notificationEmail);
                    variables.put(STUDY_NAME, email.getStudyName());
                    variables.put(STUDY_USERS, newStudyUsers);
                    variables.put(SERVER_ADDRESS, shanoirServerAddress + "study/edit/" + email.getStudyId());
                    final String content = build("notifyStudyAdminStudyUsersAdded", variables);
                    LOG.info(content);
                    messageHelper.setText(content, true);
                };
                // Send the message
                LOG.info("Sending study-users-added mail to {} for study {}", studyAdmin.getUsername(), email.getStudyId());
                mailSender.send(messagePreparator);
            }
        }

        // Also send email to every added user
        for (User studyUser : newStudyUsers) {
            MimeMessagePreparator messagePreparator = mimeMessage -> {
                final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
                this.setFromAdministrator(messageHelper);
                messageHelper.setTo(studyUser.getEmail());
                messageHelper.setSubject(subject("Welcome to " + email.getStudyName()));
                final Map<String, Object> variables = new HashMap<>();
                variables.put(FIRSTNAME, studyUser.getFirstName());
                variables.put(LASTNAME, studyUser.getLastName());
                variables.put(STUDY_NAME, email.getStudyName());
                final String content = build("notifyUserAddedToStudy", variables);
                LOG.info(content);
                messageHelper.setText(content, true);
            };
            // Send the message
            LOG.info("Sending user-added mail to {} for study {}", studyUser.getUsername(), email.getStudyId());
            mailSender.send(messagePreparator);
        }
    }

    @Override
    public void notifyStudyManagerAccessRequest(AccessRequest createdRequest) {
        // Find requester users
        User user = userRepository.findById(createdRequest.getUser().getId()).orElse(null);

        // get study admin
        List<User> studyAdmins = this.findStudyAdmin(createdRequest.getStudyId());

        if (!CollectionUtils.isEmpty(studyAdmins)) {
            for (User studyAdmin : studyAdmins) {
                MimeMessagePreparator messagePreparator = mimeMessage -> {
                    final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
                    this.setFromAdministrator(messageHelper);
                    messageHelper.setTo(studyAdmin.getEmail());
                    messageHelper.setSubject(subject("Member(s) access request to " + createdRequest.getStudyName()));
                    final Map<String, Object> variables = new HashMap<>();
                    variables.put(FIRSTNAME, studyAdmin.getFirstName());
                    variables.put(LASTNAME, studyAdmin.getLastName());
                    variables.put(EMAIL, user != null ? user.getEmail() : notificationEmail);
                    variables.put(STUDY_NAME, createdRequest.getStudyName());
                    variables.put(MOTIVATION, createdRequest.getMotivation());
                    variables.put(USERNAME, createdRequest.getUser().getUsername());
                    final String content = build("notifyStudyAdminAccessRequest", variables);
                    LOG.info(content);
                    messageHelper.setText(content, true);
                };
                // Send the message
                LOG.info("Sending study-users-added mail to {} for study {}", studyAdmin.getUsername(), createdRequest.getStudyId());
                mailSender.send(messagePreparator);
            }
        }
    }

    /**
     * This method allows to get all study admins for a given study
     * @param studyId the study id we want the admins of
     * @return the list of admins
     */
    private List<User> findStudyAdmin(Long studyId) {
        List<Long> adminsId =  (List<Long>) this.rabbitTemplate.convertSendAndReceive(RabbitMQConfiguration.STUDY_ADMINS_QUEUE, studyId);
        if (adminsId == null || adminsId.isEmpty()) {
            return Collections.emptyList();
        }
        return this.userRepository.findByIdIn(adminsId);
    }

    /** Invites a user that is not in shanoir yet. */
    @Override
    public void inviteToStudy(StudyInvitationEmail email) {

        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(email.getInvitedMail());
            messageHelper.setSubject(subject("Access to study " + email.getStudyName()));
            final Map<String, Object> variables = new HashMap<>();
            variables.put(STUDY_NAME, email.getStudyName());
            // access-request/study/1
            variables.put(SERVER_ADDRESS, shanoirServerAddress + "access-request/study/" + email.getStudyId());
            // account/study/1/account-request
            variables.put(SERVER_ADDRESS_PUBLIC, buildInvitationLink(email));
            final String content = build("notifyAnonymousInvitation", variables);
            messageHelper.setText(content, true);
        };
        // Send the message
        LOG.error("User with mail {} invited in study {}", email.getInvitedMail(), email.getStudyId());
        mailSender.send(messagePreparator);
    }

    private String buildInvitationLink(StudyInvitationEmail email) {
        String link = shanoirServerAddress + "account/study/" + email.getStudyId() + "/account-request";
        List<String> params = new ArrayList<>();
        if (email.getFunction() != null) {
            params.add("function=" + URLEncoder.encode(email.getFunction()));
        }
        if (email.getStudyName() != null) {
            params.add("study=" + URLEncoder.encode(email.getStudyName()));
        }
        if (email.getInvitationIssuer() != null) {
            params.add("from=" + URLEncoder.encode(email.getInvitationIssuer()));
        }
        if (!params.isEmpty()) {
            link += "?";
            link += String.join("&", params);
        }
        return link;
    }

    /**
     * Notify a user its study request was refused
     * @param refusedRequest the refused access request
     */
    public void notifyUserRefusedFromStudy(AccessRequest refusedRequest) {
        User user = refusedRequest.getUser();
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject(subject("Access to study " + refusedRequest.getStudyName()));
            final Map<String, Object> variables = new HashMap<>();
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put(STUDY_NAME, refusedRequest.getStudyName());
            final String content = build("notifyUserRefusedToStudy", variables);
            LOG.info(content);
            messageHelper.setText(content, true);
        };
        // Send the message
        LOG.info("Sending study-users REFUSED mail to {} for study {}", user.getUsername(), refusedRequest.getStudyId());
        mailSender.send(messagePreparator);
    }

    @Override
    public void notifyDuaDraftCreation(DuaDraftWrapper mail) {
        Optional<User> user = userRepository.findById(mail.getSenderUserId());
        if (user.isEmpty()) {
            throw new IllegalStateException("cannot find the dua draft issuer, given id : " + mail.getSenderUserId());
        } else {
            MimeMessagePreparator messagePreparator = mimeMessage -> {
                final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
                this.setFromUser(messageHelper, user.get());
                messageHelper.setTo(mail.getRecipienEmailAddress());
                messageHelper.setSubject(subject("pleaser help configure DUA for study " + mail.getStudyName()));
                final Map<String, Object> variables = new HashMap<>();
                variables.put(FIRSTNAME, user.get().getFirstName());
                variables.put(LASTNAME, user.get().getLastName());
                variables.put(STUDY_NAME, mail.getStudyName());
                variables.put(LINK, mail.getDuaLink());
                final String content = build("notifyDuaDraftCreation", variables);
                messageHelper.setText(content, true);
            };
            // Send the message
            LOG.info("Sending notifyDuaDraftCreation mail from {} for study {}", user.get().getId(), mail.getStudyName());
            mailSender.send(messagePreparator);

            messagePreparator = mimeMessage -> {
                final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
                this.setFromAdministrator(messageHelper);
                messageHelper.setTo(user.get().getEmail());
                messageHelper.setSubject(subject("DUA draft created for study " + mail.getStudyName()));
                final Map<String, Object> variables = new HashMap<>();
                variables.put(STUDY_NAME, mail.getStudyName());
                variables.put(LINK, mail.getDuaLink());
                final String content = build("notifyStudyAdminDuaDraftCreation", variables);
                messageHelper.setText(content, true);
            };
            // Send the message
            LOG.info("Sending notifyStudyAdminDuaDraftCreation mail to {} for study {}", user.get().getId(), mail.getStudyName());
            mailSender.send(messagePreparator);
        }
    }

    public void notifyUserPasswordRequiresUpdate(final User user, LocalDate expirationDate) {
        MimeMessagePreparator messagePreparator = mimeMessage -> {
            final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
            this.setFromAdministrator(messageHelper);
            messageHelper.setTo(user.getEmail());
            messageHelper.setSubject("Shanoir password expiration");
            final Map<String, Object> variables = new HashMap<>();
            variables.put(FIRSTNAME, user.getFirstName());
            variables.put(LASTNAME, user.getLastName());
            variables.put(SERVER_ADDRESS, shanoirServerAddress);
            variables.put(EXPIRATION_DATE, FORMATTER.format(expirationDate));
            variables.put(SERVER_HOME_PAGE_ADDRESS, shanoirServerAddress + "/welcome");
            final String content = build("notifyUserPasswordRequiresUpdate", variables);
            messageHelper.setText(content, true);
        };
        mailSender.send(messagePreparator);
    }

    private Map<String, Object> buildStudyEmailVariables(User user, EmailStudy email, String shanoirServerAddress) {
        Map<String, Object> variables = new HashMap<>();

        // User who performed action info
        variables.put(FIRSTNAME, user.getFirstName());
        variables.put(LASTNAME, user.getLastName());
        variables.put(EMAIL, user.getEmail());
        variables.put(SERVER_ADDRESS, shanoirServerAddress + "study/details/" + email.getStudyId());

        // Study core fields
        variables.put(STUDY_NAME, email.getStudyName());
        variables.put("description", email.getDescription());
        variables.put("license", email.getLicense());
        variables.put("startDate", email.getStartDate());
        variables.put("endDate", email.getEndDate());
        variables.put("studyStatus", email.getStudyStatus());
        variables.put("profile", email.getProfile());
        variables.put("studyCardPolicy", email.getStudyCardPolicy());
        variables.put("clinical", email.isClinical());
        variables.put("challenge", email.isChallenge());
        variables.put("action", email.getAction());

        // Extra details
        variables.put("expectedNbOfSubjects", email.getExpectedNbOfSubjects());
        variables.put("averageExaminationSize", email.getAverageExaminationSize());
        variables.put("estimatedTotalVolume", email.getEstimatedTotalVolume());
        variables.put("expectedNbOfCenters", email.getExpectedNbOfCenters());
        variables.put("inclusionRate", email.getInclusionRate());
        variables.put("inclusionRateUnit", email.getInclusionRateUnit());
        variables.put("sponsor", email.getSponsor());
        variables.put("principalInvestigator", email.getPrincipalInvestigator());
        variables.put("scientificAdvisor", email.getScientificAdvisor());

        return variables;
    }

    @Override
    public void sendMassEmail(final List<User> recipients, final String subject, final String content,
            final User sender, final String studyName) {
        // escape any markup, keep only the line breaks of the announcement
        final String htmlContent = HtmlUtils.htmlEscape(content)
                .replace("\r\n", "\n").replace("\n", "<br/>");
        // members are told which study the email is about, and who wrote to them
        final String studySubject = studyName == null ? subject : "[" + studyName + "] " + subject;
        final String fullSubject = subject(studySubject);
        final String senderName = sender == null ? null : sender.getFirstName() + " " + sender.getLastName();
        int sent = 0;
        for (final User recipient : recipients) {
            try {
                final MimeMessagePreparator messagePreparator = mimeMessage -> {
                    final MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage);
                    setFromAdministrator(messageHelper);
                    if (studyName != null && sender != null && sender.getEmail() != null) {
                        // answering a study email reaches its author, not the administrators
                        messageHelper.setReplyTo(sender.getEmail());
                    }
                    messageHelper.setTo(recipient.getEmail());
                    messageHelper.setSubject(fullSubject);
                    final Map<String, Object> variables = new HashMap<>();
                    variables.put(FIRSTNAME, recipient.getFirstName());
                    variables.put(LASTNAME, recipient.getLastName());
                    variables.put(CONTENT, htmlContent);
                    variables.put("senderName", senderName);
                    variables.put("studyName", studyName);
                    messageHelper.setText(build("massEmail", variables), true);
                };
                mailSender.send(messagePreparator);
                sent++;
            } catch (Exception e) {
                LOG.error("Mass email: could not send to {}, skipping this recipient", recipient.getEmail(), e);
            }
        }
        LOG.info("Mass email '{}' sent to {} of {} recipients", fullSubject, sent, recipients.size());
    }
}
