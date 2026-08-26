package org.eclipse.persistence.testing.tests.jpa.dynamic.xml;

import org.eclipse.persistence.dynamic.DynamicEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * Static entity mapped in XML for hybrid dynamic/static mapping tests.
 */
public class XmlStaticCompany {

    private Integer id;
    private String name;
    private String country;
    private List<DynamicEntity> departments = new ArrayList<>();

    public XmlStaticCompany() {}

    public XmlStaticCompany(String name, String country) {
        this.name = name;
        this.country = country;
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }

    public List<DynamicEntity> getDepartments() {
        return departments;
    }

    public void setDepartments(List<DynamicEntity> departments) {
        this.departments = departments;
    }
}
