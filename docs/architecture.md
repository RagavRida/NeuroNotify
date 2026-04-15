# NeuroNotify Architecture

## System Overview

```mermaid
graph TB
    subgraph Android System
        NS[System Notifications]
    end
    
    subgraph NeuroNotify App
        NLS[NotificationListenerService]
        NC[Notification Cache<br/>Room DB]
        
        subgraph Context Engine
            TCP[Time/Calendar Provider]
            DSP[Device State Provider]
            LCP[Location Provider]
            MCP[Motion Provider]
            CTX[Context Aggregator]
        end
        
        subgraph Behavior Model
            BT[Behavior Tracker]
            PS[Priority Scorer]
            RL[Reinforcement Updater]
        end
        
        subgraph AI Decision Engine
            PP[Prompt Builder]
            LLM[LLM Inference<br/>On-device/Cloud]
            DP[Decision Parser]
        end
        
        subgraph Rendering Layer
            NB[Notification Builder]
            NG[Notification Grouper]
            DND[DND Handler]
        end
        
        UI[User Interface]
    end
    
    NS --> NLS
    NLS --> NC
    NC --> PP
    
    TCP --> CTX
    DSP --> CTX
    LCP --> CTX
    MCP --> CTX
    CTX --> PP
    
    BT --> PS
    PS --> PP
    RL --> PS
    
    PP --> LLM
    LLM --> DP
    DP --> NB
    NB --> NG
    NG --> DND
    DND --> NS
    
    UI --> CTX
    UI --> PS
    UI --> DND
```

## Clean Architecture Layers

```
┌─────────────────────────────────────────────────────────────────┐
│                        PRESENTATION LAYER                        │
│  ┌──────────┐  ┌──────────┐  ┌──────────┐  ┌──────────┐        │
│  │  Compose │  │ ViewModels│  │Navigation│  │  Themes  │        │
│  │  Screens │  │           │  │          │  │          │        │
│  └──────────┘  └──────────┘  └──────────┘  └──────────┘        │
└─────────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│                         DOMAIN LAYER                             │
│  ┌──────────┐  ┌──────────┐  ┌──────────┐  ┌──────────┐        │
│  │ Use Cases│  │  Models  │  │Repository│  │ Policies │        │
│  │          │  │(Entities)│  │Interfaces│  │          │        │
│  └──────────┘  └──────────┘  └──────────┘  └──────────┘        │
└─────────────────────────────────────────────────────────────────┘
                              │
                              ▼
┌─────────────────────────────────────────────────────────────────┐
│                          DATA LAYER                              │
│  ┌──────────┐  ┌──────────┐  ┌──────────┐  ┌──────────┐        │
│  │  Room DB │  │  Repos   │  │ Network  │  │ Services │        │
│  │  DAOs    │  │(Impls)   │  │ (Retrofit│  │(Listener,│        │
│  │          │  │          │  │  OkHttp) │  │ Context) │        │
│  └──────────┘  └──────────┘  └──────────┘  └──────────┘        │
└─────────────────────────────────────────────────────────────────┘
```

## Data Flow

```
Notification Arrives
       │
       ▼
┌──────────────────────┐
│ NotificationListener │  Extract: app, title, body, sender
│      Service         │
└──────────────────────┘
       │
       ▼
┌──────────────────────┐
│   Room Database      │  Store raw notification
│   (Cache)            │
└──────────────────────┘
       │
       ├──────────────────────────────────────┐
       ▼                                      ▼
┌──────────────────────┐            ┌──────────────────────┐
│   Context Engine     │            │   Priority Scorer    │
│   - Time/Calendar    │            │   - Historical data  │
│   - Device State     │            │   - User behavior    │
│   - Location         │            │                      │
│   - Motion           │            │                      │
└──────────────────────┘            └──────────────────────┘
       │                                      │
       └──────────────────┬───────────────────┘
                          ▼
                ┌──────────────────────┐
                │   AI Decision Engine │
                │   - Check overrides  │
                │   - Apply mode rules │
                │   - LLM inference    │
                └──────────────────────┘
                          │
                          ▼
                ┌──────────────────────┐
                │ Decision: notify_now │
                │ delay, silent, or    │
                │ discard              │
                └──────────────────────┘
                          │
         ┌────────────────┼────────────────┐
         ▼                ▼                ▼
   ┌──────────┐    ┌──────────┐    ┌──────────┐
   │ Deliver  │    │  Delay   │    │  Store   │
   │   Now    │    │(WorkMgr) │    │ Silently │
   └──────────┘    └──────────┘    └──────────┘
         │                │
         ▼                ▼
   ┌──────────────────────────┐
   │  NotificationRenderer    │
   │  - Cancel original       │
   │  - Build AI notification │
   │  - Apply grouping        │
   └──────────────────────────┘
```

## Component Dependencies

```
NotificationCaptureService
├── NotificationDao
├── ContextEngine
│   ├── TimeCalendarProvider
│   ├── DeviceStateProvider
│   ├── LocationProvider
│   └── MotionProvider
├── AIDecisionEngine
│   ├── LLMInference (Cloud/OnDevice)
│   ├── PriorityScorer
│   ├── AppOverrideDao
│   └── UserPreferencesDao
└── NotificationRenderer
    └── WorkManager
```

## Technology Stack

| Component | Technology |
|-----------|------------|
| UI Framework | Jetpack Compose |
| Architecture | Clean + MVVM |
| DI | Hilt |
| Database | Room |
| Async | Kotlin Coroutines + Flow |
| Background | WorkManager |
| Network | Retrofit + OkHttp |
| ML (On-device) | ONNX Runtime Mobile |
| Location | Fused Location Provider |
| Activity | Activity Recognition API |
