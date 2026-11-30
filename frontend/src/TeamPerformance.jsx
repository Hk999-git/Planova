import { useState } from "react";
import { Avatar } from "./WorkspaceVisuals";

const durationNumber = new Intl.NumberFormat(undefined, { maximumFractionDigits: 1 });
const roleLabels = { DEVELOPER: "Developer", REPORTING: "Reporting", TESTER: "Tester" };

function formatDuration(milliseconds) {
  const minutes = milliseconds / 60_000;
  if (minutes < 1) return "<1 min";
  if (minutes < 60) return durationNumber.format(minutes) + " min";
  if (minutes < 1_440) return durationNumber.format(minutes / 60) + " hr";
  return durationNumber.format(minutes / 1_440) + " days";
}

export default function TeamPerformance({ rows, uncredited }) {
  const [sort, setSort] = useState("closed");
  const ranked = [...rows].sort((first, second) => {
    const byClosed = second.closed - first.closed;
    const byTime = (first.median ?? Number.MAX_SAFE_INTEGER) - (second.median ?? Number.MAX_SAFE_INTEGER);
    return (sort === "closed" ? byClosed || byTime : byTime || byClosed)
      || first.name.localeCompare(second.name);
  });
  const maxClosed = Math.max(0, ...rows.map(({ closed }) => closed));

  return (
    <section className="panel performance-report" aria-labelledby="teamPerformanceHeading">
      <div className="performance-heading">
        <div>
          <h2 id="teamPerformanceHeading">Team performance</h2>
          <p>Compare task closures and median time to close for the selected dates.</p>
        </div>
        <div className="performance-sort">
          <label htmlFor="performanceSort">Sort by</label>
          <select id="performanceSort" value={sort} onChange={(event) => setSort(event.target.value)}>
            <option value="closed">Most tasks closed</option>
            <option value="time">Shortest median time</option>
          </select>
        </div>
      </div>
      {!maxClosed && <p className="performance-empty">No closures credited to team members in this date range.</p>}
      <div className="performance-table-wrap">
        <table className="performance-table" aria-labelledby="teamPerformanceHeading">
          <thead>
            <tr><th scope="col">Team member</th><th scope="col">Tasks closed</th><th scope="col">Median time to close</th></tr>
          </thead>
          <tbody>
            {ranked.map(({ id, name, role, closed, timed, median }) => (
              <tr key={id}>
                <th scope="row">
                  <div className="performance-member">
                    <Avatar name={name} role={role} />
                    <span>{name}<small>{roleLabels[role]}</small></span>
                  </div>
                </th>
                <td>
                  <strong>{closed}</strong>
                  <span className="performance-bar" aria-hidden="true">
                    <span style={{ width: (maxClosed ? closed / maxClosed * 100 : 0) + "%" }} />
                  </span>
                </td>
                <td>
                  <strong>{median === null ? "—" : formatDuration(median)}</strong>
                  <small>{timed ? `Based on ${timed} of ${closed}` : "No timed closures"}</small>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="report-note">
        Each task counts once if it was still Done at the end of the range. Time is elapsed from the first In Progress
        entry in its final work cycle to Done. Closures without a recorded start count toward the total.
      </p>
      {uncredited > 0 && (
        <p className="report-note">{uncredited} closed {uncredited === 1 ? "task has" : "tasks have"} no team member credit.</p>
      )}
    </section>
  );
}
