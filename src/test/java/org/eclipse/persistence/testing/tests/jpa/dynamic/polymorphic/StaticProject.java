package org.eclipse.persistence.testing.tests.jpa.dynamic.polymorphic;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.eclipse.persistence.dynamic.DynamicEntity;
import org.eclipse.persistence.dynamic.DynamicType;

@Entity
@Table(name = "POLY_STATIC_PROJECT")
public class StaticProject implements DynamicEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "PROJ_ID")
    private Integer id;

    @Column(name = "NAME")
    private String name;

    @Column(name = "BUDGET")
    private Double budget;

    public StaticProject() {}

    public StaticProject(String name, Double budget) {
        this.name = name;
        this.budget = budget;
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

    public Double getBudget() {
        return budget;
    }

    public void setBudget(Double budget) {
        this.budget = budget;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(String propertyName) {
        if ("id".equals(propertyName)) return (T) id;
        if ("name".equals(propertyName)) return (T) name;
        if ("budget".equals(propertyName)) return (T) budget;
        return null;
    }

    @Override
    public DynamicEntity set(String propertyName, Object value) {
        if ("id".equals(propertyName)) this.id = (Integer) value;
        if ("name".equals(propertyName)) this.name = (String) value;
        if ("budget".equals(propertyName)) this.budget = (Double) value;
        return this;
    }

    @Override
    public boolean isSet(String propertyName) {
        return true;
    }
}
