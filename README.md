# AI Smart Recipe and Meal Planning Agent

EECS 3311 project: a Java desktop app with a Swing GUI and a command-line interface. It uses Claude Haiku 5.5 to:
- recommend recipes
- organise recipes you paste in
- suggest changes to a recipe
- search your saved recipes
- plan a week of meals
- build a shopping list

## Prerequisites

- Java 17 or newer (a JDK)
- Maven 3.9 or newer
- An Anthropic API key, for the AI features

## Setup

1. Clone the repository and open a terminal in its folder.
2. Copy the example configuration to a local `.env` file:
   - macOS, Linux or PowerShell: `cp .env.example .env`
   - Windows Command Prompt: `copy .env.example .env`
3. Open `.env` and replace `YOUR_LOCAL_API_KEY_HERE` with your Anthropic API key, so the line reads `LLM_API_KEY=` followed by your key.
   - `.env` is listed in `.gitignore`, so git won't commit it.
   - Never put the key in source code or in any other file in the repository.
4. Build the project. Maven downloads the dependencies.
   ```
   mvn compile
   ```

## Run

Run these commands from the project folder, because the app reads `.env` from the folder it's started in.

- GUI: `mvn compile exec:java`
- CLI: `mvn compile exec:java -Dexec.args=--cli`

To start with 26 sample recipes already saved, from [sample-data/fixtures.json](sample-data/fixtures.json), add `--fixtures`:
- GUI: `mvn compile exec:java -Dexec.args=--fixtures`
- CLI: `mvn compile exec:java -Dexec.args="--cli --fixtures"`

Without a key, the app still starts. The non-AI features work, and the AI features show an error.

## Example usage

The inputs below come from [sample-data/demo-data.txt](sample-data/demo-data.txt).

1. **Profile tab:** set "Dietary restrictions" to `vegetarian` and save.
2. **Pantry tab:** add `Eggs` with quantity `6`.
3. **Recipes tab → Add personal recipe:** paste one of the sample recipes. The AI splits it into fields and saves it.
4. **Recommend tab:** ask for `A quick dinner using eggs and spinach`, then save one of the suggestions.
5. **Recipes tab:**
   - Select a recipe and favourite it.
   - Choose Edit and ask the AI `How can I make this serve 4?`, then Save.
   - Search for `Something I can eat for breakfast`.
6. **Meal Plan tab:** click a slot to choose a recipe, or generate a plan with `High protein, nothing over 30 minutes`. Then make a shopping list.

The CLI has the same features under numbered menus. Where you type several lines, such as a pasted recipe, finish with a line reading `END`.

## Tests

```
mvn test
```

This runs the JUnit tests in `src/test/java/recipeagent/`. They don't need an API key or an internet connection once Maven has downloaded the dependencies.

## KUMA evaluation

The evaluation runs the agent in Docker, through `java -jar my-agent.jar --eval-session`. You need Docker running, an Anthropic API key and a KUMA API key. These commands are for Bash or Zsh on macOS or Linux, starting in the project folder.

Each evaluation session starts with the 26 recipes from [sample-data/fixtures.json](sample-data/fixtures.json) (3 of them favourites), the pantry in [sample-data/eval-pantry.json](sample-data/eval-pantry.json), an empty profile and an empty meal plan. Both files are packaged inside the JAR. Plain text goes to the recommendation chat. Commands reach the other features:

| Command | What it does |
|---|---|
| `/help` | Lists the commands with an example each |
| `/recipes [page]` | Lists the saved recipes, 24 per page, favourites marked ★ |
| `/view <recipe name>` | Shows a saved recipe |
| `/save <number>` | Saves a recipe from the latest chat suggestions |
| `/add <recipe text>` | Reads a pasted recipe and saves it |
| `/search <description>` | Finds matching saved recipes |
| `/edit <recipe name>` | Opens a saved recipe for editing |
| `/ask <change>` | Asks the AI to change the open recipe; the draft isn't saved yet |
| `/apply` | Saves the draft |
| `/discard` | Throws the draft away |
| `/plan <criteria>` | Plans meals for the week and shows the 7 × 3 grid |
| `/plan-saved <criteria>` | The same, using only saved recipes |
| `/shopping` | Shopping list for the planned meals, leaving out pantry items |
| `/shopping-all` | Shopping list for the planned meals, including pantry items |
| `/pantry`, `/pantry add <name>: <quantity>`, `/pantry remove <name>` | Shows or changes the pantry |
| `/profile`, `/profile <setting>: <value>` | Shows or changes the profile |
| `/favourite <recipe name>` | Marks or unmarks a favourite |

Recipe names match in any capitals. Each command is also recorded in the trace as a tool call.

1. Build the JAR and the Docker image:
   ```bash
   mvn clean package
   cd course-demo
   cp ../target/my-agent.jar my-agent.jar
   mkdir -p results
   docker build -t java-agent-eval:course .
   ```
2. Enter your Anthropic (Claude) API key. It isn't shown as you type, and it lasts until you close the terminal:
   ```bash
   printf 'Claude API key: '; IFS= read -rs LLM_API_KEY; echo
   export LLM_API_KEY
   ```
3. Run the local check (preflight). It uses your Claude key but no KUMA credits, and should end with `Preflight: execution PASS`:
   ```bash
   export PREFLIGHT_INPUTS='["/search something quick with eggs", "/edit French Toast", "/ask make it dairy-free", "/apply", "/view French Toast"]'
   docker run --rm -e LLM_API_KEY -e PREFLIGHT_INPUTS \
     --mount "type=bind,source=$PWD/results,target=/results" \
     java-agent-eval:course python preflight.py
   ```
4. Run the official evaluation. Each run generates and judges one Case, uses KUMA credits, and should end with `Run state: report_ready`:
   ```bash
   printf 'KUMA API key: '; IFS= read -rs KUMA_API_KEY; echo
   export KUMA_API_KEY
   export KUMA_MAX_STEPS=5
   docker run --rm -e KUMA_API_KEY -e LLM_API_KEY -e KUMA_MAX_STEPS \
     --mount "type=bind,source=$PWD/results,target=/results" \
     java-agent-eval:course
   ```
   To repeat this until ten Cases are complete, run `bash run_cases.sh`. It carries on if a run crashes, stops after 15 attempts, and saves each run's output in `evidence/logs/`.

The Case and its report are saved in `course-demo/results/` as `run_<id>-case.json` and `run_<id>.json`. The agent is described to KUMA in [course-demo/requirement.md](course-demo/requirement.md). Rebuild the image after changing that file or the code.

## Notes

- Data is kept in memory only, so it is lost when the app closes.
- The source code is in `src/main/java/recipeagent/`.
