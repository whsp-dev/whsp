import { buildCli, CLI_RUNS_HERE } from './app/whsp-cli';

// Links the real `whsp` CLI once, before any worker starts, when it is older than its sources. Each spec that runs it used to link
// it in its own beforeAll, so after a CLI change two workers (the phone one too, before its skip) raced the same Gradle link and one
// failed.
export default function globalSetup(): void {
	if (CLI_RUNS_HERE) buildCli();
}
