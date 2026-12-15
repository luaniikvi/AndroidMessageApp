package com.example.androidmessageapp.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.Objects;
import java.util.UUID;

@Entity(
        tableName = "users",
        indices = {@Index(value = {"email"}, unique = true)}
)
public class UserEntity {
    @PrimaryKey
    @NonNull
    private String id;
    @NonNull
    private String email;
    @NonNull
    private String name;

    public UserEntity() {}

    @Ignore
    public UserEntity(@NonNull String email, @NonNull String name) {
        this.id = UUID.randomUUID().toString();
        this.email = email;
        this.name = name.trim();
    }

    @NonNull
    public String getId() {
        return id;
    }

    public void setId(@NonNull String id) {
        this.id = Objects.requireNonNull(id, "id is marked non-null but is null");
    }

    @NonNull
    public String getEmail() {
        return email;
    }

    public void setEmail(@NonNull String email) {
        this.email = Objects.requireNonNull(email, "email is marked non-null but is null");
    }

    @NonNull
    public String getName() {
        return name;
    }

    public void setName(@NonNull String name) {
        this.name = Objects.requireNonNull(name, "name is marked non-null but is null");
    }
}
