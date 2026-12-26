package com.krikbuzz.match;

import com.krikbuzz.match.engine.Ball;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;

@Repository
public class BallRepo {
    private final JdbcClient db;

    BallRepo(JdbcClient db) {
        this.db = db;
    }

    void insert(String matchId, Ball b) {
        db.sql("""
                insert into balls (match_id, seq, game_no, innings, over_no, ball_in_over, striker, non_striker, bowler,
                  bat_runs, extra_runs, extra_type, wicket_type, player_out, created_at)
                values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""")
                .params(matchId, b.seq(), b.gameNo(), b.innings(), b.overNo(), b.ballInOver(), b.striker(),
                        b.nonStriker(), b.bowler(), b.batRuns(), b.extraRuns(), b.extraType(), b.wicketType(),
                        b.playerOut(), new Timestamp(b.createdAtMillis()))
                .update();
    }

    /** Balls after {@code since}, ascending, each with the innings score just after it. */
    public List<Messages.BallMessage> after(String matchId, long since, int limit) {
        return db.sql("""
                select * from (
                  select b.*, c.text as commentary,
                    sum(b.bat_runs + b.extra_runs) over w as s_runs,
                    count(b.wicket_type) over w as s_wickets,
                    count(*) filter (where b.extra_type is null or b.extra_type not in ('wide','noball')) over w as s_legal
                  from balls b
                  left join commentary c on c.match_id = b.match_id and c.seq = b.seq
                  where b.match_id = :match and b.seq <= :since + :limit and b.game_no >= coalesce(
                    (select game_no from balls where match_id = :match and seq > :since order by seq limit 1), 2147483647)
                    -- and no later game than the page reaches, so a long history is not rescanned for every page
                    and b.game_no <= coalesce((select game_no from balls where match_id = :match
                      and seq <= :since + :limit order by seq desc limit 1), 2147483647)
                  window w as (partition by b.game_no, b.innings order by b.seq)
                ) t where seq > :since order by seq limit :limit""")
                .param("match", matchId).param("since", since).param("limit", limit)
                .query((rs, i) -> Messages.BallMessage.of(matchId, ball(rs), rs.getInt("s_runs"),
                        rs.getInt("s_wickets"), rs.getInt("s_legal"), rs.getString("commentary")))
                .list();
    }

    /** Stored balls used to rebuild state: from the start of {@code fromGame}, after {@code afterSeq}. */
    List<Ball> raw(String matchId, int fromGame, long afterSeq) {
        return db.sql("select * from balls where match_id = ? and game_no >= ? and seq > ? order by seq")
                .params(matchId, fromGame, afterSeq)
                .query((rs, i) -> ball(rs)).list();
    }

    private static Ball ball(ResultSet rs) throws SQLException {
        return new Ball(rs.getLong("seq"), rs.getInt("game_no"), rs.getInt("innings"), rs.getInt("over_no"),
                rs.getInt("ball_in_over"), rs.getString("striker"), rs.getString("non_striker"), rs.getString("bowler"),
                rs.getInt("bat_runs"), rs.getInt("extra_runs"), rs.getString("extra_type"), rs.getString("wicket_type"),
                rs.getString("player_out"), rs.getTimestamp("created_at").getTime());
    }
}
