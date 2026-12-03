/**
 * Copyright (c) 2013, Redsolution LTD. All rights reserved.
 *
 * This file is part of Xabber project; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License, Version 3.
 *
 * Xabber is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License,
 * along with this program. If not, see http://www.gnu.org/licenses/.
 */
package com.xabber.xmpp.ssn;

import com.xabber.xmpp.PacketExtension;
import com.xabber.xmpp.ProviderUtils;

import org.jivesoftware.smackx.xdata.FormField;
import org.jivesoftware.smackx.xdata.FormFieldWithOptions;
import org.jivesoftware.smackx.xdata.ListSingleFormField;
import org.jivesoftware.smack.util.XmlStringBuilder;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smackx.xdata.packet.DataForm;
import org.xmlpull.v1.XmlSerializer;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * Packet extension for Stanza Session Negotiation.
 * <p/>
 * http://xmpp.org/extensions/xep-0155.html
 *
 * @author alexander.ivanov
 */
public class Feature extends PacketExtension {

    private static final String NAMESPACE = "http://jabber.org/protocol/feature-neg";
    private static final String ELEMENT_NAME = "feature";

    public static final String FORM_TYPE_FIELD = "FORM_TYPE";
    public static final String FORM_TYPE_VALUE = "urn:xmpp:ssn";
    private static final String ACCEPT_FIELD = "accept";
    private static final String RENEGOTIATE_FIELD = "renegotiate";
    private static final String TERMINATE_FIELD = "terminate";
    public static final String LOGGING_FIELD = "logging";
    private static final String DISCLOSURE_FIELD = "disclosure";
    private static final String SECURITY_FIELD = "security";

    private DataForm dataForm;

    public Feature() {
    }

    public Feature(DataForm dataForm) {
        this();
        setDataForm(dataForm);
    }

    @Override
    public void serializeContent(XmlSerializer serializer) throws IOException {
    }

    @Override
    public boolean isValid() {
        if (dataForm == null)
            return false;
        DataForm.Type dataFormType = getDataFormType();
        if (dataFormType == null || dataFormType == DataForm.Type.cancel)
            return false;
        int selected = 0;
        if (getAcceptValue() != null)
            selected += 1;
        if (getRenegotiateValue() != null)
            selected += 1;
        if (getTerminateValue() != null) {
            if (!getTerminateValue()
                    || dataFormType != DataForm.Type.submit)
                return false;
            selected += 1;
        }
        if (selected != 1)
            return false;
        return FORM_TYPE_VALUE.equals(getValue(FORM_TYPE_FIELD));
    }

    @Override
    public String getElementName() {
        return ELEMENT_NAME;
    }

    @Override
    public String getNamespace() {
        return NAMESPACE;
    }

    public DataForm getDataForm() {
        return dataForm;
    }

    public void setDataForm(DataForm dataForm) {
        this.dataForm = dataForm;
    }

    public static DataForm.Builder createDataForm(DataForm.Type type) {
        return DataForm.builder(type).addField(FormField.buildHiddenFormType(FORM_TYPE_VALUE));
    }

    private static void addRequiredBooleanField(DataForm.Builder form, String name,
                                               String label, boolean value) {
        form.addField(FormField.booleanBuilder(name).setRequired(true).setLabel(label).setValue(value).build());
    }

    public static void addAcceptField(DataForm.Builder form, boolean value) {
        addRequiredBooleanField(form, ACCEPT_FIELD, "Accept this session?", value);
    }

    public static void addRenegotiateField(DataForm.Builder form, boolean value) {
        addRequiredBooleanField(form, RENEGOTIATE_FIELD, "Renegotiate?", value);
    }

    public static void addTerminateField(DataForm.Builder form) {
        addRequiredBooleanField(form, TERMINATE_FIELD, null, true);
    }

    public static void addLoggingField(DataForm.Builder form, LoggingValue[] options, LoggingValue value) {
        ListSingleFormField.Builder field = FormField.listSingleBuilder(LOGGING_FIELD)
                .setRequired(true).setLabel("Message logging").setValue(value.name());
        if (options != null) for (LoggingValue option : options) field.addOption(option.createOption());
        form.addField(field.build());
    }

    public static void addDisclosureField(DataForm.Builder form, DisclosureValue[] options, DisclosureValue value) {
        ListSingleFormField.Builder field = FormField.listSingleBuilder(DISCLOSURE_FIELD)
                .setLabel("Disclosure of content, decryption keys or identities").setValue(value.name());
        if (options != null) for (DisclosureValue option : options) field.addOption(option.createOption());
        form.addField(field.build());
    }

    public static void addSecurityField(DataForm.Builder form, SecurityValue[] options, SecurityValue value) {
        ListSingleFormField.Builder field = FormField.listSingleBuilder(SECURITY_FIELD)
                .setLabel("Minimum security level").setValue(value.name());
        if (options != null) for (SecurityValue option : options) field.addOption(option.createOption());
        form.addField(field.build());
    }

    @Override
    public String toXML(XmlEnvironment xmlEnvironment) {
        XmlStringBuilder xml = new XmlStringBuilder(this, xmlEnvironment).rightAngleBracket();
        if (dataForm != null) xml.append(dataForm);
        return xml.closeElement(this).toString();
    }

    private FormField getField(String name) {
        for (FormField field : dataForm.getFields()) {
            if (name.equals(field.getFieldName()))
                return field;
        }
        return null;
    }

    public Collection<LoggingValue> getLoggingOptions() {
        FormField field = getField(LOGGING_FIELD);
        if (field == null) {
            return null;
        }
        Collection<LoggingValue> collection = new ArrayList<>();
        List<FormField.Option> options = field instanceof FormFieldWithOptions
                ? ((FormFieldWithOptions) field).getOptions() : java.util.Collections.emptyList();

        for (FormField.Option option : options) {
            collection.add(LoggingValue.fromString(option.getValue().getValue().toString()));
        }

        return collection;
    }

    public Collection<DisclosureValue> getDisclosureOptions() {
        FormField field = getField(DISCLOSURE_FIELD);
        if (field == null) {
            return null;
        }
        Collection<DisclosureValue> collection = new ArrayList<>();
        List<FormField.Option> options = field instanceof FormFieldWithOptions
                ? ((FormFieldWithOptions) field).getOptions() : java.util.Collections.emptyList();
        for (FormField.Option option : options) {
            collection.add(DisclosureValue.fromString(option.getValue().getValue().toString()));
        }
        return collection;
    }

    public Collection<SecurityValue> getSecurityOptions() {
        FormField field = getField(SECURITY_FIELD);
        if (field == null) {
            return null;
        }
        Collection<SecurityValue> collection = new ArrayList<>();
        List<FormField.Option> options = field instanceof FormFieldWithOptions
                ? ((FormFieldWithOptions) field).getOptions() : java.util.Collections.emptyList();
        for (FormField.Option option : options) {
            collection.add(SecurityValue.fromString(option.getValue().getValue().toString()));
        }
        return collection;
    }

    private String getValue(String name) {
        FormField field = getField(name);
        if (field == null)
            return null;

        List<String> values = field.getValuesAsString();
        if (values.isEmpty()) {
            return null;
        }

        return values.get(0);
    }

    public LoggingValue getLoggingValue() {
        String value = getValue(LOGGING_FIELD);
        try {
            return LoggingValue.fromString(value);
        } catch (NoSuchElementException e) {
            return null;
        }
    }

    public Boolean getAcceptValue() {
        return ProviderUtils.parseBoolean(getValue(ACCEPT_FIELD));
    }

    public Boolean getRenegotiateValue() {
        return ProviderUtils.parseBoolean(getValue(RENEGOTIATE_FIELD));
    }

    public Boolean getTerminateValue() {
        return ProviderUtils.parseBoolean(getValue(TERMINATE_FIELD));
    }

    public DataForm.Type getDataFormType() {
        try {
            return dataForm.getType();
        } catch (NoSuchElementException e) {
            return null;
        }
    }

}
