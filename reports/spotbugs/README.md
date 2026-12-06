<!-- AI-assisted. -->

# SpotBugs before and after

SpotBugs 4.9.8 analyzed the compiled service code from `src/main/java`. The
[baseline run](before.xml) used default rules without exclusions and
reported **33 findings**. The [follow-up run](after.xml) reported
**zero findings and zero analysis errors** with the fixes and scoped exclusions below.

| Baseline finding | Count | What changed |
| --- | ---: | --- |
| Mutable lists exposed by `StoreSnapshotResponse` and `WaitlistDetailResponse` | 8 | Both response types now make immutable copies, so callers cannot change the response through the original list or an accessor. |
| Possible null dereference when checking PostgreSQL constraint errors | 1 | The storage code reads the optional server error details once and checks them before use. |
| A subclass could access a partially constructed `StoreSnapshotService` if initialization failed | 1 | The service is now final, preventing subclasses from defining a finalizer that could access it. |
| Spring-injected collaborators flagged as externally mutable | 23 | The filter excludes only the listed constructor and field pairs. Spring owns these shared dependencies, and the same rule still checks other fields and constructors. |

## Reproduce the runs

The baseline was captured on commit `febe8315dbe8f34a04a0d4d6cdae498776a32399` with:

```sh
mvn -DskipTests compile com.github.spotbugs:spotbugs-maven-plugin:4.9.8.4:spotbugs
```

Run the configured check from the current repository root with JDK 21:

```sh
mvn -DskipTests compile spotbugs:check
```

`mvn verify` also runs the configured check. The [exclusion filter](../../config/spotbugs/exclude.xml)
applies `EI_EXPOSE_REP2` only to the listed constructor and field combinations.
