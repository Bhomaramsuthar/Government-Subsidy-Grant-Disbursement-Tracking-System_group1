package com.sgdts.sgdts.beneficiary;

import jakarta.persistence.*;
import lombok.*;

@Entity @Table(name="jurisdiction_nodes")
@Getter @Setter @NoArgsConstructor
public class JurisdictionNode {
    @Id private java.util.UUID id;
    @Column(nullable=false) private java.util.UUID districtId;
    private java.util.UUID parentId;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=20) private Kind kind;
    @Column(nullable=false,length=32) private String code;
    @Column(nullable=false,length=100) private String name;
    @Column(nullable=false) private boolean active = true;

    public enum Kind { SUB_DISTRICT, BLOCK, LOCAL_BODY, CITY, VILLAGE, WARD }
}
