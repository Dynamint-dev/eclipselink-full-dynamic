package org.eclipse.persistence.testing.tests.jpa.dynamic.hybrid;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Static JPA Entity used in hybrid static-dynamic relationship tests.
 */
@Entity
@Table(name = "STATIC_PUBLISHER")
public class StaticPublisher {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "PUBLISHER_ID")
    private Integer id;

    @Column(name = "COMPANY_NAME")
    private String companyName;

    @Column(name = "CITY")
    private String city;

    public StaticPublisher() {}

    public StaticPublisher(String companyName, String city) {
        this.companyName = companyName;
        this.city = city;
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getCompanyName() {
        return companyName;
    }

    public void setCompanyName(String companyName) {
        this.companyName = companyName;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }
}
