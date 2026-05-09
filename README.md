# Claude Agent — Built From Scratch in Java

A minimal AI agent using the Anthropic Claude API. No frameworks, no LangChain,
no magic — just raw HTTP, a loop, and some tools.

## The Pattern

Every AI agent in existence follows this exact loop:

```
         ┌──────────────────────────────────────┐
         │           USER SENDS MESSAGE          │
         └──────────────┬───────────────────────┘
                        ▼
         ┌──────────────────────────────────────┐
         │     SEND TO CLAUDE (with tools)       │◄─────────┐
         └──────────────┬───────────────────────┘           │
                        ▼                                    │
                 ┌─────────────┐                             │
                 │ stop_reason? │                             │
                 └──────┬──────┘                             │
                        │                                    │
           ┌────────────┼────────────┐                       │
           ▼                         ▼                       │
     "end_turn"               "tool_use"                     │
     ┌──────────┐        ┌──────────────────┐                │
     │  Return   │        │ Execute tool(s)  │                │
     │  text to  │        │ locally, append  │────────────────┘
     │  user     │        │ results to chat  │
     └──────────┘        └──────────────────┘
```

That's the whole thing. Everything else is just details.

## Architecture

```
ch.zhaw.agent/
├── Agent.java              ← THE LOOP (the core, ~100 lines that matter)
├── Main.java               ← REPL entry point
├── api/
│   └── AnthropicClient.java ← Raw HTTP POST to Claude API
└── tool/
    ├── Tool.java            ← Interface (Strategy pattern - you know this)
    ├── ToolRegistry.java    ← Holds all tools, generates JSON for API
    ├── CalculatorTool.java  ← Math evaluation
    ├── FileReaderTool.java  ← Read files
    ├── FileWriterTool.java  ← Write files
    └── ShellTool.java       ← Run terminal commands
```

## How to Run

```bash
# 1. Set your API key
export ANTHROPIC_API_KEY="sk-ant-api03-..."

# 2. Build and run
./gradlew run

# Or package it:
./gradlew build
java -jar build/libs/claude-agent-1.0-SNAPSHOT.jar
```

## How to Add a New Tool

1. Create a class implementing `Tool`
2. Register it in `Main.java` with `registry.register(new YourTool())`
3. That's it — the agent will automatically see it and decide when to use it

Example skeleton:
```java
public class MyTool implements Tool {
    public String getName() { return "my_tool"; }
    public String getDescription() { return "Does something cool"; }
    public JsonObject getInputSchema() { /* JSON Schema */ }
    public String execute(JsonObject input) { /* Your logic */ }
}
```

## Key Concepts

- **Tool interface** = Strategy pattern. Each tool is a strategy.
- **ToolRegistry** = The agent's inventory of available actions.
- **Agent loop** = The perceive→think→act cycle. Runs until Claude says "end_turn".
- **System prompt** = The agent's personality and instructions.
- **Conversation history** = Full context sent to Claude each iteration.

## What Makes This an "Agent" vs a "Chatbot"?

A chatbot: User says thing → LLM responds → done.
An agent: User says thing → LLM responds OR calls tools → observes result → 
          decides next step → repeats until task is complete.

The difference is autonomy. The agent decides *on its own* when to use tools and 
when to keep going. You don't script the workflow — the LLM figures it out.
