# NeuroNotify

**AI-Powered Notification Intelligence for Android**

NeuroNotify is a production-ready AI system that acts as a universal, context-aware notification intelligence layer for Android. It replaces default app notifications with AI-generated, priority-aware, human-friendly notifications.

## Features

- 🧠 **AI Decision Engine** - LLM-powered notification processing
- 📊 **Context Awareness** - Adapts to time, location, activity, and calendar
- 🎯 **Priority Scoring** - Learns from your behavior over time
- 🔕 **Smart Filtering** - Silences unimportant notifications
- 📝 **Text Rewriting** - Concise, human-friendly notification text
- 🔒 **Privacy-First** - On-device processing with optional cloud

## Quick Start

### Prerequisites

- Android Studio Hedgehog (2023.1.1) or later
- Android SDK 34
- Kotlin 1.9.22+
- OpenAI API key (for cloud LLM)

### Setup

1. **Clone and open in Android Studio**
   ```bash
   cd NeuroNotify
   ```

2. **Configure API Key** (optional, for cloud AI)
   
   In `CloudLLMInference.kt`, set your API key:
   ```kotlin
   CloudLLMInference.setApiKey("your-openai-api-key")
   ```
   
   Or configure via app settings for runtime configuration.

3. **Build and run**
   ```bash
   ./gradlew assembleDebug
   ```

4. **Grant Permissions**
   - On first launch, grant notification listener access
   - Allow location access for context awareness
   - Allow activity recognition for motion detection

## Architecture

```
NeuroNotify/
├── data/           # Room database, DAOs, repositories
├── domain/         # Business logic, use cases
├── service/        # NotificationListenerService, background services
├── context/        # Context engine and providers
├── behavior/       # User behavior tracking and priority scoring
├── ai/             # LLM inference, prompts, decision engine
├── notification/   # Notification rendering and grouping
├── ui/             # Jetpack Compose UI
└── di/             # Hilt dependency injection
```

## Core Components

### NotificationCaptureService
Extends `NotificationListenerService` to capture all system notifications.

### ContextEngine
Aggregates context from multiple providers:
- **TimeCalendarProvider** - Time of day, calendar events
- **DeviceStateProvider** - Screen, battery, ringer mode
- **LocationProvider** - Home/work/travel detection
- **MotionProvider** - Still/walking/driving

### AIDecisionEngine
Processes notifications using:
1. Manual overrides check
2. Mode-specific rules
3. LLM inference (cloud/on-device)

### NotificationRenderer
Renders AI-processed notifications with:
- Priority-based channels
- Grouped digest notifications
- Delayed delivery via WorkManager

## AI Modes

| Mode | Behavior |
|------|----------|
| Normal | AI decides based on context |
| Deep Focus | Only critical notifications |
| Study | Educational apps only |
| Sleep | Family/emergencies only |
| Meeting | Urgent from attendees |
| Emergency | All bypass filters |

## Privacy

- No permanent notification storage (24h default)
- On-device processing available
- Cloud LLM requires explicit consent
- No data leaves device without permission

## License

MIT License - See LICENSE file for details.
