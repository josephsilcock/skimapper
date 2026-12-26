---
status: ready
release: first
---

# Check the status of lifts and runs in the source data

OpenSkiData marks each lift and run with a status, such as `operating` or `abandoned`. The resort job should use only the ones that are operating, and stop if it meets a status it doesn't know.

Found while testing [feature 020](020-prepare-resort-data.md). It isn't one of its criteria, but its spec says that a field that isn't as expected stops the build.

**Severity: low.** Nothing is wrong today: every run in the world's data of 23 December 2026 says `operating`, and every lift has a status that the job knows. If the format changed, open lifts could disappear from a resort, or an abandoned run could be used in a route. The publish summary does show how many lifts and runs were removed.

**Where:** the resort job.

**Steps**

1. In a copy of `lifts.geojson`, change the `status` of one lift in Verbier to `broken`, and build Verbier.
2. In a copy of `runs.geojson`, change the `status` of Arolla's runs to `abandoned`, and build Arolla.

- **Expected:** the first build stops and names the unknown status. The second leaves the abandoned runs out.
- **Actual:** the first counts the lift under "lifts that aren't operating" and leaves it out, with no warning. In the second, all 20 abandoned runs are still in the resort file.
