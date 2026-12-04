<!-- AI-assisted. -->

# SpotBugs reports

- [Before](before.xml) records 33 findings on `febe8315dbe8f34a04a0d4d6cdae498776a32399`
  with default rules and no filter. Command:
  `mvn -DskipTests compile com.github.spotbugs:spotbugs-maven-plugin:4.9.8.4:spotbugs`.
- [After](after.xml) records zero findings and zero analysis errors after the fixes.
  Command: `mvn -DskipTests compile spotbugs:check`, also run by `mvn verify`.

Both reports use SpotBugs 4.9.8 on compiled classes from the service's main source set.
The default run found bugs, so the project needs only one bug finder.

The two response records now copy lists at construction, preventing mutation through
either the constructor argument or the response accessor. The PostgreSQL constraint
check reads the optional server error details once before dereferencing them.
`StoreSnapshotService` is final, which prevents a subclass finalizer from observing a
partly constructed instance when Spring provider lookup throws.

The [filter](../../config/spotbugs/exclude.xml) suppresses only `EI_EXPOSE_REP2` for the
explicit class, constructor, and field combinations listed there. Those 23 findings are
Spring-injected repositories, services, workers, Redis operations, and the application
JSON mapper. They are shared collaborators whose identity and configuration are owned
by Spring, so copying them would disrupt dependency injection or change behavior.
DTO constructors, accessors, and unlisted fields remain covered by the rule.
