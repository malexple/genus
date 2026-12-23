package ru.mcs.genus.web;

import java.io.Serializable;

public class LayoutWizardState implements Serializable {

    public String name;
    public String label;
    public String sectionsText = "";
    public String relatedText = "";
    public boolean existing;
}
