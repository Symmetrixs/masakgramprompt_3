package edu.utem.ftmk.masakgramprompt.repository;

import edu.utem.ftmk.masakgramprompt.model.Reel;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;

/**
 * ReelRepository — JDBC access for the reel table.
 * Also supports joined queries that include audio/transcript status for the dashboard.
 */
@Repository
public class ReelRepository {

    private final JdbcTemplate jdbc;

    public ReelRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private RowMapper<Reel> rowMapper() {
        return (rs, rowNum) -> {
            Reel r = new Reel();
            r.setReelId(rs.getInt("reel_id"));
            r.setInfluencerId(rs.getInt("influencer_id"));
            r.setReelIdInstagram(rs.getString("reel_id_instagram"));
            r.setReelUrl(rs.getString("reel_url"));
            r.setIdentifiedByMatric(rs.getString("identified_by_matric"));
            r.setIdentifiedByName(rs.getString("identified_by_name"));
            r.setIdentifiedDate(rs.getDate("identified_date"));
            r.setCreatedAt(rs.getTimestamp("created_at"));
            return r;
        };
    }

    /** All reels with audio/transcript availability flags. */
    public List<Reel> findAllWithStatus() {
        String sql =
            "SELECT r.*, " +
            "  CASE WHEN a.audio_id IS NOT NULL THEN 'downloaded' ELSE 'pending' END AS audio_status, " +
            "  CASE WHEN t.transcript_id IS NOT NULL THEN 'transcribed' ELSE 'pending' END AS transcript_status " +
            "FROM reel r " +
            "LEFT JOIN audio_file a ON r.reel_id = a.reel_id " +
            "LEFT JOIN transcript t ON r.reel_id = t.reel_id " +
            "ORDER BY r.reel_id";
        return jdbc.query(sql, (rs, rowNum) -> {
            Reel r = rowMapper().mapRow(rs, rowNum);
            r.setAudioStatus(rs.getString("audio_status"));
            r.setTranscriptStatus(rs.getString("transcript_status"));
            return r;
        });
    }

    public Optional<Reel> findById(int reelId) {
        try {
            Reel r = jdbc.queryForObject(
                "SELECT * FROM reel WHERE reel_id = ?", rowMapper(), reelId);
            return Optional.ofNullable(r);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /** Check whether an audio file already exists for this reel. */
    public boolean hasAudio(int reelId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM audio_file WHERE reel_id = ?", Integer.class, reelId);
        return count != null && count > 0;
    }

    /** Check whether a transcript already exists for this reel. */
    public boolean hasTranscript(int reelId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM transcript WHERE reel_id = ?", Integer.class, reelId);
        return count != null && count > 0;
    }

    /** Returns the existing audio_file ID for this reel (call only after hasAudio returns true). */
    public int getAudioId(int reelId) {
        Integer id = jdbc.queryForObject(
            "SELECT audio_id FROM audio_file WHERE reel_id = ? LIMIT 1",
            Integer.class, reelId);
        return id != null ? id : -1;
    }

    /** Returns the existing transcript ID for this reel (call only after hasTranscript returns true). */
    public int getTranscriptId(int reelId) {
        Integer id = jdbc.queryForObject(
            "SELECT transcript_id FROM transcript WHERE reel_id = ? LIMIT 1",
            Integer.class, reelId);
        return id != null ? id : -1;
    }

    /** Insert a new audio_file record and return its generated ID. */
    public int insertAudioFile(int reelId, String fileName, String filePath,
                               long fileSizeBytes) {
        String sql =
            "INSERT INTO audio_file (reel_id, file_name, file_path, file_size_bytes, " +
            "file_format, file_created_at) VALUES (?, ?, ?, ?, 'mp3', NOW())";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, reelId);
            ps.setString(2, fileName);
            ps.setString(3, filePath);
            ps.setLong(4, fileSizeBytes);
            return ps;
        }, kh);
        return kh.getKey().intValue();
    }

    /** Insert a new transcript record and return its generated ID. */
    public int insertTranscript(int reelId, int audioId, String fileName, String filePath,
                                long fileSizeBytes) {
        String sql =
            "INSERT INTO transcript (reel_id, audio_id, file_name, file_path, file_size_bytes, " +
            "file_format, file_created_at) VALUES (?, ?, ?, ?, ?, 'txt', NOW())";
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, reelId);
            ps.setInt(2, audioId);
            ps.setString(3, fileName);
            ps.setString(4, filePath);
            ps.setLong(5, fileSizeBytes);
            return ps;
        }, kh);
        return kh.getKey().intValue();
    }
}