package com.nameapp.repository;

import com.nameapp.model.SongAlbum;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SongAlbumRepository extends JpaRepository<SongAlbum, Long> {
}
