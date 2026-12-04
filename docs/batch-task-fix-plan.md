# 批量任务

压缩页可为多个输入创建批量任务。`TaskType` 另有 `EXTRACT_AUDIO` 和 `CUSTOM_COMMAND`，现有批量 UI 只创建 `COMPRESS`。队列仅驻留内存，前台 `BatchTaskService` 返回 `START_NOT_STICKY`，进程退出后无自动恢复。

## 执行与状态

| 组件 | 职责 |
| --- | --- |
| `CompressFragment` | 选择输入、生成每个文件的配置与任务，调用 `BatchTaskService.start()` |
| `TaskQueueManager` | 管理待执行队列、任务记录与 `StateFlow`，供任务列表和通知读取 |
| `BatchTaskService` | 串行执行，每项失败默认等 1 秒自动重试一次。取消不重试 |
| `BatchTaskActivity` | 展示队列，取消单项，手动重试失败或已取消任务，清理已完成或已取消的记录 |
| `BatchNotificationManager` | 展示进度和完成通知，运行通知的取消动作停止整批 |

主流程为 `PENDING → RUNNING → COMPLETED / FAILED / CANCELLED`。取消待执行项时将其移出队列。取消执行中任务时，Service 更新状态并取消对应协程，`FFmpegService.executeCommand()` 的取消回调按该会话 ID 停止 FFmpeg。成功或失败的迟到回调不能覆盖 `CANCELLED`，取消不能覆盖 `COMPLETED`。

`BatchTaskActivity` 有活动 Service 时发送 `cancelTask()`，否则直接更新队列。单项取消是前台页面发出的控制命令，走 `startService()`，避免重新启动 Service 时触发必须调用 `startForeground()` 的契约。手动重试创建新 ID、重新启动或复用 Service，并保留原任务记录。暂停与恢复入口已移除。

## 与单项压缩保持一致

压缩任务成功后写旋转矩阵，有元数据复制选项时再移植 `colr` 与相机 `mdta`。其他任务不运行这些容器操作。具体顺序和格式约束见 [视频处理与元数据](video-processing.md)。

单任务 UI 的 `FFmpegService.cancelCurrentSession()` 取最近启动的活跃会话。批量和单任务并发时，单任务取消按钮可能命中批量会话。批量取消通过协程绑定自身会话。

## 回归

- `TaskQueueManagerTest` 覆盖待执行队列移除、隔离其他任务、终态保护和生成新的重试记录。
- 设备上测试取消待执行项、取消执行中项、失败后的自动和手动重试、通知栏取消整批。检查取消后下一任务可继续、失败清理输出、任务状态和进度同步。
- 2026-10-31 的原始修复记录可用 `git show d75029fa70a0:docs/batch-task-fix-plan.md` 查看。取消与重试的首批修复见 `e6ec2c4`，第二批修复见 `3db2ca9`。
