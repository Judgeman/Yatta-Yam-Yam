package com.nameapp.repository;

import com.nameapp.model.Song;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SongRepository extends JpaRepository<Song, Long> {

    /** Newest song date first, for the hidden page /music */
    List<Song> findAllByOrderBySongDateDescIdDesc();

    Optional<Song> findFirstBySha256(String sha256);

    /** The first song: the oldest song date, on the same date the one added first */
    Optional<Song> findFirstByOrderBySongDateAscIdAsc();

    @Query("select s.id from Song s")
    List<Long> findAllIds();

    /** Back to "Unsorted": the songs of an album that is being deleted */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Song s set s.album = null where s.album.id = :albumId")
    int clearAlbum(@Param("albumId") Long albumId);

    /** One more play in the jukebox; in the database, so two listeners at once both count */
    @Modifying(clearAutomatically = true)
    @Query("update Song s set s.playCount = s.playCount + 1, s.lastPlayedAt = :now where s.id = :id")
    int countPlay(@Param("id") Long id, @Param("now") LocalDateTime now);
}
