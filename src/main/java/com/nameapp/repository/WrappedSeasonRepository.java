package com.nameapp.repository;

import com.nameapp.model.WrappedSeason;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WrappedSeasonRepository extends JpaRepository<WrappedSeason, Integer> {
}
