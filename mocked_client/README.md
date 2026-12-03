<!-- AI-assisted. -->

# Restaurant client

This folder is a separate restaurant application for issue 41. It is not a page
served by the waitlist service. The host stand calls the waitlist HTTP API with
`java.net.http` and does not put the server sources on its classpath. It works
with any service that implements the same endpoints, and you choose the service
with `--base-url`, `--mode`, or `UPSTREAM_URL` (see
[Connect to the service](#connect-to-the-service-in-the-cloud)).

The same actions as the service visualizer are here, in restaurant terms:
create a waitlist, check a party in, read position and estimate, seat the next
party (`serve-next`), then mark that party served or cancelled. Priority **5**
is the party that needs the next table.

The client uses only these endpoints: `GET /health`, `POST /waitlists`,
`GET /waitlists/{id}`, `POST /waitlists/{id}/entries`,
`GET /waitlists/{id}/entries/{entryId}`, `POST /waitlists/{id}/serve-next`, and
`PATCH /waitlists/{id}/entries/{entryId}`. The stand refuses to forward any other
path, so it cannot be used to reach anything else on the service.

The waitlist API stores entries but not guest names, party sizes, notes, or a
list of rooms. The host stand saves those in
`~/.cvnstack/mocked-client-book-local.json` and
`~/.cvnstack/mocked-client-book-gcp.json`, so they survive a restart and show up
in any browser that opens that stand. Delete a file to start that service's
stand from an empty book. These details belong to one copy of the client. A
second copy sees the same entries, each tagged with the copy that added it, but
shows a generic "Guest" for parties it did not add, because the service does not
return names.

## Build

Use JDK 21.

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
mvn -f mocked_client/pom.xml test
mvn -f mocked_client/pom.xml checkstyle:check
mvn -f mocked_client/pom.xml -DskipTests package
```

The runnable jar is `mocked_client/target/mocked-client.jar`.

## Run against a local waitlist port

Start the waitlist service on port 8080, then either talk to that port directly:

```bash
mocked_client/scripts/call-local-port.sh 8080
```

or boot the host stand on this machine and let it call that port:

```bash
mocked_client/scripts/run-local.sh
```

Open <http://127.0.0.1:8090>. The stand listens only on loopback. Its upstream
starts at `http://localhost:8080`. The Local / Cloud control in the header
switches the upstream and reloads the book saved for that service.

`call-local-port.sh` does not start the host stand. `BASE_URL` replaces the
port when you want the same script to call another origin.

## Connect to the service in the cloud

The waitlist service runs on Cloud Run in the `cvnstack` project:

```text
https://cvnstack-service-xgl4tzechq-uc.a.run.app
```

`GET /health` on that origin returns `{"status":"UP"}`. Three ways to point the
client at it, or at any other service that implements the same API:

| How | Use it when |
| --- | --- |
| `--mode gcp` | You want the team's Cloud Run service. This is the built-in default for `gcp`. |
| `--base-url https://your-service` | You want a different origin, such as a staging copy or another team's implementation. The flag wins over `--mode`. |
| `UPSTREAM_URL=https://your-service` | You cannot pass flags, for example in a container. The flag wins over this variable. |

`mocked_client/scripts/run-gcp.sh` builds the jar and starts the stand against the
Cloud Run service. To point it elsewhere:

```bash
mocked_client/scripts/run-gcp.sh --base-url https://your-service
```

The command-line actions take the same options:

```bash
java -jar mocked_client/target/mocked-client.jar health --mode gcp
java -jar mocked_client/target/mocked-client.jar create-waitlist \
  --mode gcp --name "Dining room 1" --max-length 10 --minutes 5
java -jar mocked_client/target/mocked-client.jar check-in \
  --mode gcp --waitlist WAITLIST_ID --name "Rush table" --priority 5
java -jar mocked_client/target/mocked-client.jar position \
  --mode gcp --waitlist WAITLIST_ID --entry ENTRY_ID
java -jar mocked_client/target/mocked-client.jar serve-next \
  --mode gcp --waitlist WAITLIST_ID
java -jar mocked_client/target/mocked-client.jar served \
  --mode gcp --waitlist WAITLIST_ID --entry ENTRY_ID
```

The page header shows the upstream origin in use and whether the service answers
(`Kitchen link up` or `down`). No credentials are needed.

## How the service tells client instances apart

Every request the client sends carries one HTTP header:

```text
X-Client-Instance: <instance id>
```

The instance id identifies one running copy of the client. The service requires
it on every request that changes data (`POST /waitlists`,
`POST /waitlists/{id}/entries`, `PATCH` and `DELETE` of an entry, and
`POST /waitlists/{id}/serve-next`). A missing or blank header is **400**
`INVALID_REQUEST`. `GET` requests do not need it.

The service stores the id in PostgreSQL on the waitlist or entry row that the
request created. It returns it as `clientInstance` on every read of that row.
Later calls still send the header, but they do not overwrite who created the row.
So when two copies share a waitlist, each entry says which copy added it, and the
service can attribute every create and change to one instance. Two copies can
share one waitlist, or use separate ones. The id is how the service keeps them
apart.

How a copy picks its id:

1. `--instance-id ID`, or the `CLIENT_INSTANCE_ID` variable. The two cloud copies use
   this, with fixed ids `gcp-client-a` and `gcp-client-b`.
2. Otherwise a random UUID is created once and saved in
   `~/.cvnstack/mocked-client-instance`. The same laptop sends the same id on every
   run. A different laptop creates its own, so it differs.

The page shows the difference. A colored band at the top names the copy: its label,
where it runs, its instance id, and the service it calls. On the waiting list, each
party carries a tag, `This client` or `From <id>`. The room heading says which copy
opened it. The tag text is the `clientInstance` value the service returned.

## Run two copies at once

Run `mocked_client/scripts/run-gcp.sh` on each laptop. The terminal prints a
`Label` line (defaulting to the machine name) and an `Instance` line that must
differ between machines. Name each copy so it is easy to tell apart on screen:

```bash
mocked_client/scripts/run-gcp.sh --label "Shawn laptop" --location "Morningside"
```

Paste the waitlist id from the first copy into the second copy's "Join an open
room" box to share one waitlist, or open separate rooms to keep them apart.

## Deployed copies on Google Cloud

Two copies of the client run on Cloud Run in the `cvnstack` project, in different
regions so they are visibly separate machines. Each page has its own colored band.

| Copy | Label | Region | Instance id | URL |
| --- | --- | --- | --- | --- |
| A | Client A | us-central1 | `gcp-client-a` | <https://cvnstack-client-a-xgl4tzechq-uc.a.run.app> |
| B | Client B | us-east1 | `gcp-client-b` | <https://cvnstack-client-b-xgl4tzechq-ue.a.run.app> |

Both call the Cloud Run waitlist service above. They are locked to that service,
so the Local / Cloud control is hidden. Each copy keeps one running container, so
the book it saves lives for the life of that container. Redeploying clears it.

Demo, from two laptops or two browser windows:

1. Open Client A. Open a room, add two parties.
2. Copy the room's book id, shown under the room name.
3. Open Client B. Paste the id into "Join an open room".
4. Add a party from B, then refresh A. The list shows tags `This client` and
   `From gcp-client-a` or `From gcp-client-b`, so each party is traced to the copy
   that added it.
5. Open a separate room in B instead of joining A's to show two copies working
   independently.

Deploy or redeploy both copies (needs `gcloud`, Docker, JDK 21, and access to the
project):

```bash
mocked_client/scripts/deploy-gcp.sh
```

The script packages the jar, builds `mocked_client/Dockerfile` for `linux/amd64`,
pushes it to Artifact Registry, and deploys `cvnstack-client-a` and
`cvnstack-client-b`. Each copy is named by environment variables:

| Variable | Meaning |
| --- | --- |
| `CLIENT_LABEL` | Name in the colored band and the browser tab |
| `CLIENT_LOCATION` | Where it runs, shown next to the label |
| `CLIENT_INSTANCE_ID` | Value sent as `X-Client-Instance` |
| `UPSTREAM_URL` | Waitlist service origin |
| `LOCK_UPSTREAM` | `true` hides the Local / Cloud control |
| `BIND_HOST` | Bind address. The container uses `0.0.0.0`; laptops use loopback. |

The same values are available as flags: `--label`, `--location`, `--instance-id`,
`--base-url`, `--lock-upstream`, and `--host`.

The end-to-end inputs and expected results are in
[docs/e2e-checklist.md](../docs/e2e-checklist.md).
