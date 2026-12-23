package ru.mcs.genus.web;

import ru.mcs.genus.pivot.model.FieldType;

import java.io.Serializable;

public class FieldWizardState implements Serializable {

    public FieldType type;
    public String label;
    public String fieldName;
    public String helpText;
    public String referenceObject;
    public String globalValueSet;
    public String valuesText;
    public boolean required;
    public boolean indexed;
    public boolean unique;
    public Integer length;
}
