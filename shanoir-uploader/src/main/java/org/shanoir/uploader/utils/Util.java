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

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.FilenameFilter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLDecoder;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Enumeration;
import java.util.GregorianCalendar;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.TimeZone;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import javax.xml.datatype.DatatypeConfigurationException;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;

import org.apache.commons.lang3.StringUtils;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.core5.http.HttpResponse;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.shanoir.ng.utils.Utils;
import org.shanoir.uploader.ShUpConfig;
import org.shanoir.uploader.ShanoirUploader;
import org.shanoir.uploader.dicom.anonymize.Pseudonymizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.core.JsonGenerationException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.datatype.jdk8.Jdk8Module;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 *
 * Util class needed by the ImportDetailsListener controller
 *
 * @author mkain
 * @author atouboul
 *
 */
public final class Util {

    private static final String DATE_PATTERN = "dd/MM/yyyy";

    private static final Logger LOG = LoggerFactory.getLogger(Util.class);

    /** Time pattern. */
    public static final String TIME_PATTERN = "HH'h'mm'm'ss's'";

    /** Time pattern for file system. */
    public static final String TIME_PATTERN_FILE_SYSTEM = "yyyy_MM_dd_HH_mm_ss_SSS";

    public static ObjectMapper mapper = new ObjectMapper();

    public static ObjectWriter objectWriter;

    static {
        mapper
                .registerModule(new JavaTimeModule())
                .registerModule(new Jdk8Module())
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        objectWriter = mapper.writer().withDefaultPrettyPrinter();
    }

    /**
     * Convert an array into its string representation.
     *
     * @param array the array
     *
     * @return the string[]
     */
    public static String arrayToString(final Object[] array) {
        String result = "null";
        if (array != null) {
            result = "[";
            if (array.length > 0) {
                for (int i = 0; i < array.length; i++) {
                    final Object obj = array[i];
                    if (obj != null) {
                        result += obj.toString();
                    }
                    if (i != array.length - 1) {
                        result += ", ";
                    }
                }
            }
            result += "]";
        }
        return result;
    }

    /**
     * Try to compute patient first name from dicom tags. eg TOM^HANKS -> return TOM
     *
     * @param name the name of the patient
     *
     * @return the patient first name
     */
    public static String computeFirstName(final String name) {
        if (name != null) {
            final String[] names = name.split("\\^");
            if (names != null && names.length == 2) {
                return names[1];
            }
        }
        return name;
    }

    /**
     * Try to compute patient last name from dicom tags. eg TOM^HANKS -> return
     * HANKS
     *
     * @param name the name of the patient
     *
     * @return the patient last name
     */
    public static String computeLastName(final String name) {
        if (name != null) {
            final String[] names = name.split("\\^");
            if (names != null && names.length == 2) {
                return names[0];
            }
        }
        return name;
    }

    public static LocalDate convertToLocalDateViaInstant(Date dateToConvert) {
        return dateToConvert.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    public static void copyFileFromJar(final String fileName, final File file) {
        InputStream iS = null;
        FileOutputStream fOS = null;
        try {
            iS = Util.class.getResourceAsStream("/" + fileName);
            if (iS != null) {
                file.createNewFile();
                fOS = new FileOutputStream(file);
                byte[] buffer = new byte[1024];
                int len;
                while ((len = iS.read(buffer)) != -1) {
                    fOS.write(buffer, 0, len);
                }
            }
        } catch (FileNotFoundException e) {
            LOG.error(e.getMessage());
        } catch (IOException e) {
            LOG.error(e.getMessage());
        } finally {
            try {
                if (iS != null) {
                    iS.close();
                }
                if (fOS != null) {
                    fOS.close();
                }
            } catch (IOException e) {
                LOG.error(e.getMessage());
            }
        }
    }

    public static void copyFileUsingStream(File source, File dest) throws IOException {
        InputStream is = null;
        OutputStream os = null;
        try {
            is = new FileInputStream(source);
            os = new FileOutputStream(dest);
            byte[] buffer = new byte[1024];
            int length;
            while ((length = is.read(buffer)) > 0) {
                os.write(buffer, 0, length);
            }
        } finally {
            is.close();
            os.close();
        }
    }

    /**
     * Copy the contents of pseudonymus folder into .SU
     *
     * @param folderName
     */
    public static void copyPseudonymusFolder(String folderName) {
        LOG.info("start " + folderName + " copy");
        final File destinationFolder = new File(ShUpConfig.shanoirUploaderFolder + File.separator + folderName);
        boolean propertiesExists = destinationFolder.exists();
        if (propertiesExists) {
            // do nothing
            LOG.info(folderName + " folder already exists.");
        } else {
            try {
                // create pseudonymus folder
                destinationFolder.mkdirs();
                String[] folderContents = getResourceListing(ShanoirUploader.class,
                        Pseudonymizer.PSEUDONYMUS_FOLDER + "/");
                for (int i = 0; i < folderContents.length; i++) {
                    final File subDestinationFolder = new File(ShUpConfig.shanoirUploaderFolder + File.separator
                            + folderName + File.separator + folderContents[i]);
                    // create folders inside pseudonymus folder
                    subDestinationFolder.mkdir();
                    // copy files
                    String[] subFolderContents = getResourceListing(ShanoirUploader.class,
                            Pseudonymizer.PSEUDONYMUS_FOLDER + "/" + folderContents[i] + "/");
                    for (int j = 0; j < subFolderContents.length; j++) {
                        final File destinationFolder2 = new File(
                                ShUpConfig.shanoirUploaderFolder + File.separator + folderName + File.separator
                                        + folderContents[i] + File.separator + subFolderContents[j]);
                        copyFileFromJar(folderName + "/" + folderContents[i] + "/" + subFolderContents[j],
                                destinationFolder2);
                        LOG.info(folderName + "/" + folderContents[i] + "/" + subFolderContents[j]
                                + " successfully copied");
                    }
                }
                LOG.info("end " + folderName + " copy");
            } catch (Exception e) {
                LOG.error(folderName + " could not be copied: " + e.getMessage(), e);
            }
        }
    }

    /**
     * Encrypts the given password property with AES-256-GCM and stores the
     * properties file in the shanoirUploaderFolder.
     *
     * If the password is empty it is stored as empty string. If encryption fails,
     * nothing is written, so an existing file is never overwritten with an empty password.
     *
     * @param shanoirUploaderFolder
     * @param propertyObject
     * @param propertyFile
     * @param passwordPropertyName
     */
    public static void encryptPasswordAndCopyPropertiesFile(File shanoirUploaderFolder, Properties propertyObject,
            String propertyFile, final String passwordPropertyName) {
        final String clearPassword = propertyObject.getProperty(passwordPropertyName);
        if (clearPassword != null && !clearPassword.isEmpty()) {
            final String encryptedPassword = ShUpConfig.encryption.cryptEncryptedString(clearPassword);
            if (encryptedPassword.isEmpty()) {
                LOG.error("Password property '" + passwordPropertyName
                        + "' could not be encrypted, properties file '" + propertyFile + "' was not written.");
                return;
            }
            propertyObject.setProperty(passwordPropertyName, encryptedPassword);
        } else {
            propertyObject.setProperty(passwordPropertyName, "");
        }
        final File propertiesFile = new File(shanoirUploaderFolder, propertyFile);
        try (OutputStream out = new FileOutputStream(propertiesFile)) {
            propertyObject.store(out, "Configuration");
        } catch (IOException e) {
            LOG.error(e.getMessage(), e);
        }
    }

    public static String generateErrorMessage(ResourceBundle resourceBundle, String message, boolean contactAdmin) {
        if (contactAdmin) {
            return "<html><body><p>" + resourceBundle.getString(message) + "</p><p><i>"
                    + resourceBundle.getString("shanoir.uploader.systemErrorDialog.contactAdmin")
                    + "</i></p></body></html>";
        } else {
            return "<html><body><p>" + resourceBundle.getString(message) + "</p></body></html>";
        }
    }

    /**
     * For OFSEP, do not transfer the real birth date but the first day of the year
     *
     * @return the date of the first day of the year
     */
    public static Date getFirstDayOfTheYear(Date pBirthDate) {
        if (LOG.isDebugEnabled()) {
            LOG.debug("getFirstDayOfTheYear : Begin");
            LOG.debug("getFirstDayOfTheYear : current subject birth date=" + pBirthDate);
        }

        if (pBirthDate != null) {
            final GregorianCalendar birthDate = new GregorianCalendar();
            birthDate.setTime(pBirthDate);
            // set day and month to 01/01
            birthDate.set(Calendar.MONTH, Calendar.JANUARY);
            birthDate.set(Calendar.DAY_OF_MONTH, 1);
            birthDate.set(Calendar.HOUR, 1);
            if (LOG.isDebugEnabled()) {
                LOG.debug("getFirstDayOfTheYear : anonymity birth date=" + birthDate.getTime());
                LOG.debug("getFirstDayOfTheYear : End");
            }

            return birthDate.getTime();
        }

        LOG.debug("getFirstDayOfTheYear : End - return null");

        return null;
    }

    /**
     * Generic method for converting Json object (of type list) to a list of pojo.
     *
     * @param List<T>
     */
    public static <T> List<T> getMappedList(CloseableHttpResponse response, Class<T> classname) {
        StringBuffer result = new StringBuffer();
        result = readStringBuffer(response);
        if (result != null) {
            mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
            try {
                JavaType type = mapper.getTypeFactory().constructCollectionType(List.class, classname);
                List<T> myObjects = mapper.readValue(result.toString(), type);
                return myObjects;
            } catch (JsonGenerationException e) {
                LOG.error(e.getMessage(), e);
            } catch (JsonMappingException e) {
                LOG.error(e.getMessage(), e);
            } catch (IOException e) {
                LOG.error(e.getMessage(), e);
            }
        }
        return null;
    }

    public static <T> T getMappedObject(CloseableHttpResponse response, Class<T> classname) {
        StringBuffer result = new StringBuffer();
        result = readStringBuffer(response);
        if (result != null) {
            mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
            try {
                JavaType type = mapper.constructType(classname);
                T myObjects = mapper.readValue(result.toString(), type);
                return myObjects;
            } catch (JsonGenerationException e) {
                LOG.error(e.getMessage(), e);
            } catch (JsonMappingException e) {
                LOG.error(e.getMessage(), e);
            } catch (IOException e) {
                LOG.error(e.getMessage(), e);
            }
        }
        return null;
    }

    public static <T> List<T> getMappedPageContent(CloseableHttpResponse response, Class<T> clazz) throws IOException {
        try {
            String responseBody = EntityUtils.toString(response.getEntity());
            JsonNode root = mapper.readTree(responseBody);
            JsonNode contentNode = root.get("content");
            JavaType type = mapper.getTypeFactory()
                    .constructCollectionType(List.class, clazz);
            return mapper.readValue(contentNode.toString(), type);
        } catch (Exception e) {
            LOG.error(e.getMessage(), e);
        }
        return null;
    }

    /**
     * List directory contents for a resource folder. Not recursive. This is
     * basically a brute-force implementation. Works for regular files and also
     * JARs.
     *
     * @param clazz Any java class that lives in the same place as the resources you
     *              want.
     * @param path  Should end with "/", but not start with one.
     * @return Just the name of each member item, not the full paths.
     * @throws URISyntaxException
     * @throws IOException
     */
    static String[] getResourceListing(Class clazz, String path) throws URISyntaxException, IOException {
        URL dirURL = clazz.getClassLoader().getResource(path);
        if (dirURL != null && dirURL.getProtocol().equals("file")) {
            /* A file path: easy enough */
            return new File(dirURL.toURI()).list();
        }

        if (dirURL == null) {
            /*
             * In case of a jar file, we can't actually find a directory. Have to assume the
             * same jar as clazz.
             */
            String me = clazz.getName().replace(".", "/") + ".class";
            dirURL = clazz.getClassLoader().getResource(me);
        }

        if (dirURL.getProtocol().equals("jar")) {
            /* A JAR path */
            String jarPath = dirURL.getPath().substring(5, dirURL.getPath().indexOf("!")); // strip
                                                                                           // out
                                                                                           // only
                                                                                           // the
                                                                                           // JAR
                                                                                           // file
            JarFile jar = new JarFile(URLDecoder.decode(jarPath, "UTF-8"));
            Enumeration<JarEntry> entries = jar.entries(); // gives ALL entries
                                                           // in jar
            Set<String> result = new HashSet<String>(); // avoid duplicates in
                                                        // case it is a
                                                        // sub-directory
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                if (name.startsWith(path)) { // filter according to the path
                    String entry = name.substring(path.length());
                    int checkSubdir = entry.indexOf("/");
                    if (checkSubdir >= 0) {
                        // if it is a sub-directory, we just return the directory
                        // name
                        entry = entry.substring(0, checkSubdir);
                    }
                    result.add(entry);
                }
            }
            return result.toArray(new String[result.size()]);
        }

        throw new UnsupportedOperationException("Cannot list files for URL " + dirURL);
    }

    public static boolean isHttpResponseValid(HttpResponse response) {
        int code = response.getCode();
        switch (code) {
            case 200:
                return true;
            case 204:
                return true;
            case 401:
                LOG.warn("Error " + code + " : Rest Service is reachable but you are not authorized to access it.");
                return false;
            case 403:
                LOG.warn("Error " + code + " : Rest Service is reachable but it is forbidden to access it.");
                return false;
            case 404:
                LOG.warn("Error " + code + " : Rest Service is not reachable.");
                return false;
            case 500:
                LOG.warn("Error " + code + " : Rest Service is not reachable.");
                return false;
            default:
                LOG.warn("Error " + code + " : An error has occured.");
                return false;
        }
    }

    /**
     * List all the folders of the given directory.
     *
     * @param serieFolder the serie folder
     *
     * @return the list< file>
     */
    public static List<File> listFolders(File serieFolder) {
        List<File> result = null;
        if (serieFolder != null) {
            result = new ArrayList<File>();
            final File[] listFiles = serieFolder.listFiles();
            for (final File file : listFiles) {
                if (file.isDirectory() && !file.getName().equals("tmp")) {
                    result.add(file);
                }
            }
        }
        Collections.sort(result, new Comparator<File>() {
            @Override
            public int compare(File f1, File f2) {
                return Long.compare(f1.lastModified(), f2.lastModified());
            }
        });
        return result;
    }

    /**
     * method for deserializing HttpResponse in a StringBuffer
     */
    public static StringBuffer readStringBuffer(CloseableHttpResponse response) {
        if (response == null) {
            return null;
        } else {
            BufferedReader rd = null;
            try {
                rd = new BufferedReader(new InputStreamReader(response.getEntity().getContent()));
            } catch (UnsupportedOperationException e2) {
                LOG.error("Error on methode util.readStringBuffer()", e2);
            } catch (IOException e2) {
                LOG.error("Error on methode util.readStringBuffer()", e2);
            }
            StringBuffer result = new StringBuffer();
            String line = "";
            try {
                while ((line = rd.readLine()) != null) {
                    result.append(line);
                }
            } catch (IOException e2) {
                LOG.error("Error on methode util.readStringBuffer()", e2);
            }
            return result;
        }
    }

    /*
     * Converts java.util.Date to javax.xml.datatype.XMLGregorianCalendar
     */
    public static XMLGregorianCalendar toXMLGregorianCalendar(Date date) {
        GregorianCalendar gCalendar = new GregorianCalendar();
        gCalendar.setTimeZone(TimeZone.getTimeZone("UTC"));
        gCalendar.setTime(date);
        XMLGregorianCalendar xmlCalendar = null;
        try {
            xmlCalendar = DatatypeFactory.newInstance().newXMLGregorianCalendar(gCalendar);
        } catch (DatatypeConfigurationException ex) {
            LOG.error("Error on methode util.XMLGregorianCalendar() Unable to convert date to XML GREGORIAN DATE",
                    ex);
        }
        return xmlCalendar;
    }

    /*
     * Converts XMLGregorianCalendar to java.util.Date in Java
     */
    public static Date toDate(XMLGregorianCalendar calendar) {
        if (calendar == null) {
            return null;
        }
        return calendar.toGregorianCalendar().getTime();
    }

    /**
     * Returns a collection of files that match the given filter for the given
     * directory.
     *
     * @param directory the directory to look up
     * @param filter    the filter on file names
     * @param recurse   true if search in sub-folders
     *
     * @return a collection of files
     */
    public static Collection<File> listFiles(final File directory, final FilenameFilter filter, final boolean recurse) {
        List<File> files = new ArrayList<>();
        collectFiles(directory, filter, recurse, files);
        return files;
    }

    private static void collectFiles(final File directory, final FilenameFilter filter,
                                      final boolean recurse, final List<File> result) {
        File[] entries = directory.listFiles();
        if (entries == null) {
            return; // not a directory, or couldn't be read
        }
        for (File entry : entries) {
            if (filter == null || filter.accept(directory, entry.getName())) {
                result.add(entry);
            }
            if (recurse && entry.isDirectory()) {
                collectFiles(entry, filter, recurse, result);
            }
        }
    }

    /**
     * Formats a date according to the pattern ShanoirConstants.TIME_PATTERN.
     *
     * @param date
     * @return
     */
    public static String formatTimePattern(final Date date) {
        if (date != null) {
            final SimpleDateFormat formatter = new SimpleDateFormat(TIME_PATTERN);
            return formatter.format(date);
        }
        return null;
    }

    /**
     * Returns the current time stamp usable for file systems.
     *
     * @return
     */
    public static String getCurrentTimeStampForFS() {
        SimpleDateFormat sdfDate = new SimpleDateFormat(TIME_PATTERN_FILE_SYSTEM);
        Date now = new Date();
        String strDate = sdfDate.format(now);
        return strDate;
    }

    public static String convertLocalDateToString(final LocalDate localDate) {
        DateTimeFormatter pattern = DateTimeFormatter.ofPattern(DATE_PATTERN);
        return localDate.format(pattern);
    }

    public static LocalDate convertStringToLocalDate(final String date) {
        DateTimeFormatter pattern = DateTimeFormatter.ofPattern(DATE_PATTERN);
        return LocalDate.parse(date, pattern);
    }

    /**
     * Value of a patient identifier (name, IPP, birth date...) to write in the logs:
     * its SHA-256, to hide it while still following all the log lines of a same
     * patient, or "<empty>" when it is null or blank.
     */
    public static String maskForLog(String value) {
        if (StringUtils.isBlank(value)) {
            return "<empty>";
        }
        return Utils.sha256(value);
    }

}
