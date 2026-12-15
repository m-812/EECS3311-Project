"""Copy each KUMA run into evidence/ with a readable summary, and add a blank review for each new Case."""

import json
import re
import shutil
from pathlib import Path

ROOT = Path(__file__).parent
RESULTS = ROOT / "results"
RUNS = RESULTS / ".kuma" / "runs"
EVIDENCE = ROOT / "evidence"
REVIEWS = ROOT / "case-reviews.md"
SECRET = re.compile(r"sk-ant-|dfx_[A-Za-z0-9]|Bearer ")


def load(path):
    return json.loads(path.read_text(encoding="utf-8"))


def quote(text):
    return "\n".join("> " + line for line in str(text).splitlines())


def copy(files, folder):
    folder.mkdir(parents=True, exist_ok=True)
    for file in files:
        if SECRET.search(file.read_text(encoding="utf-8")):
            raise SystemExit(f"Possible key in {file}. Nothing was copied from it.")
        shutil.copyfile(file, folder / file.name)


def summary(name, case_file, report_file, steps):
    case, report = load(case_file), load(report_file)
    group = case["integrity"]["executed_strategy_group"]
    judged = {step["step_id"]: step for step in report["extensions"].get("step_results", [])}
    lines = [
        f"# {name}: {case['case']['title']}", "",
        "| | |", "|---|---|",
        f"| Run ID | `{report['run_id']}` |",
        f"| Case ID | `{case['case']['case_id']}` |",
        f"| Strategy Group | `{group['strategy_group_id']}` version {group['strategy_group_version']} |",
        f"| Strategy used | `{case['case']['strategy_id']}` |",
        f"| Inputs | {len(case['case']['steps'])} given, {len(steps)} answered |",
        f"| Judge | **{report['status']}**, {report['confidence']} confidence, {report['stop_reason']} |",
        f"| Issues / evidence gaps | {len(report['issues'])} / {len(report['evidence_gaps'])} |", "",
        "## Scenario", "", quote(case["case"]["description"]), "",
    ]
    for number, (step, file) in enumerate(zip(case["case"]["steps"], steps), start=1):
        answer = load(file)
        trace = answer["extensions"].get("trace_evidence", {})
        spans = trace.get("spans", [])
        lines += [
            f"## Turn {number}", "", "**KUMA's input**", "", quote(step["prompt"]), "",
            "**The agent's answer**", "", quote(answer["output"]), "",
            f"- Judge: {judged.get(step['step_id'], {}).get('verdict', 'not given')}",
            f"- Model calls recorded: {sum('model_content' in span for span in spans)}",
            f"- Tool calls recorded: {sum('tool_content_status' in span for span in spans)}",
            f"- Trace: {answer['capture_status']['traces']['status']} {trace.get('reasons', [])}", "",
        ]
    assessment = {
        key: value["status"] for key, value in report["extensions"].get("assessment", {}).items()
        if isinstance(value, dict) and "status" in value
    }
    details = {"issues": report["issues"], "evidence_gaps": report["evidence_gaps"], "assessment": assessment}
    lines += ["## Judge details", "", "```json", json.dumps(details, indent=2, ensure_ascii=False), "```", ""]
    return "\n".join(lines), report, case


def review(name, report, case):
    return f"""
## {name}

- **Run ID:** `{report['run_id']}` ([data](evidence/{name.lower().replace(' ', '-')}/summary.md))
- **Title:** {case['case']['title']}
- **Inputs:** {len(case['case']['steps'])}
- **Judge:** {report['status']}, {report['confidence']} confidence, {len(report['issues'])} issues, {len(report['evidence_gaps'])} evidence gaps
- **Commands and features used:**
- **Requirement tested (BR-01 to BR-10):**
- **Scenario and key inputs, in my words:**
- **Does it fit what the agent is documented to do?**
- **What I expected:**
- **What happened, and which turn decides it:**
- **What the evidence shows, and what is missing:**
- **My judgment (correct / incorrect / cannot determine) and why:**
- **Do I agree with the Judge?**
"""


def main():
    EVIDENCE.mkdir(exist_ok=True)
    known = {}
    for folder in EVIDENCE.iterdir():
        for file in folder.glob("run_*-case.json"):
            known[file.name] = folder.name
    cases = sorted(RESULTS.glob("run_*-case.json"), key=lambda file: file.stat().st_mtime)
    done = [file for file in cases if (RESULTS / file.name.replace("-case", "")).exists()]
    for file in done:
        if file.name not in known:
            count = len(known) + 1
            known[file.name] = f"case-{count:02}" if count <= 10 else f"retest-{count - 10:02}"
        folder = known[file.name]
        name = folder.replace("-", " ").capitalize()
        report_file = RESULTS / file.name.replace("-case", "")
        steps = sorted((RUNS / report_file.stem / "submissions").glob("step-*.json"))
        copy([file, report_file, *steps], EVIDENCE / folder)
        text, report, case = summary(name, file, report_file, steps)
        (EVIDENCE / folder / "summary.md").write_text(text, encoding="utf-8")
        reviews = REVIEWS.read_text(encoding="utf-8") if REVIEWS.exists() else "# Case reviews\n"
        if report["run_id"] not in reviews:
            REVIEWS.write_text(reviews + review(name, report, case), encoding="utf-8")
        print(f"{name}: {report['status']}, {len(steps)} inputs, {case['case']['title']}")
    for file in cases:
        if file not in done:
            run_id = file.name.replace("-case.json", "")
            steps = sorted((RUNS / run_id / "submissions").glob("step-*.json"))
            copy([file, *steps], EVIDENCE / "incomplete" / run_id)
            print(f"No report, not counted: {file.name}")
    official = {file.name.replace("-case.json", "") for file in cases}
    for run in RUNS.iterdir() if RUNS.exists() else []:
        steps = sorted((run / "submissions").glob("step-*.json"))
        if run.name not in official and steps:
            copy(steps, EVIDENCE / "preflight" / run.name)
    print(f"{min(len(done), 10)} of 10 Cases completed")


if __name__ == "__main__":
    main()
