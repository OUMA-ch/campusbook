package com.campusbook.room;

import java.util.HashSet;
import java.util.Set;

import com.campusbook.equipment.Equipment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;

@Entity
@Table(name = "rooms")
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    @Column(nullable = false)
    private int capacity;

    @Column(nullable = false)
    private boolean active = true;

    @ManyToMany
    @JoinTable(name = "room_equipments",
            joinColumns = @JoinColumn(name = "room_id"),
            inverseJoinColumns = @JoinColumn(name = "equipment_id"))
    private Set<Equipment> equipments = new HashSet<>();

    protected Room() {
        // required by JPA
    }

    public Room(String name, int capacity, Set<Equipment> equipments) {
        this.name = name;
        this.capacity = capacity;
        this.equipments = new HashSet<>(equipments);
    }

    public void update(String name, int capacity, Set<Equipment> equipments, boolean active) {
        this.name = name;
        this.capacity = capacity;
        this.active = active;
        this.equipments.clear();
        this.equipments.addAll(equipments);
    }

    public void changeActive(boolean active) {
        this.active = active;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getCapacity() {
        return capacity;
    }

    public boolean isActive() {
        return active;
    }

    public Set<Equipment> getEquipments() {
        return equipments;
    }
}
