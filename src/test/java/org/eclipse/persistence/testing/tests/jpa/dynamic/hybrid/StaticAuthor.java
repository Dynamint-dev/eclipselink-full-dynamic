package org.eclipse.persistence.testing.tests.jpa.dynamic.hybrid;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.eclipse.persistence.dynamic.DynamicEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * Static JPA Entity used in hybrid static-dynamic relationship tests.
 */
@Entity
@Table(name = "STATIC_AUTHOR")
public class StaticAuthor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "AUTHOR_ID")
    private Integer id;

    @Column(name = "NAME")
    private String name;

    @Transient
    private List<DynamicEntity> books = new ArrayList<>();

    public StaticAuthor() {}

    public StaticAuthor(String name) {
        this.name = name;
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

    public List<DynamicEntity> getBooks() {
        return books;
    }

    public void setBooks(List<DynamicEntity> books) {
        this.books = books;
    }
}
