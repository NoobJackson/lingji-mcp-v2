package com.lingji.mcp.ipd.tool.payload.workitem;

/**
 * IPD 工作项类型。系统设备类支持 RR/SF/IR/SR/AR/TASK/BUG，
 * 独立软件类支持 RR/SF/IR/US/TASK/BUG，云服务类支持 RR/EPIC/FE/US/TASK/BUG。
 */
public enum WorkItemType {
    RR,
    SF,
    IR,
    SR,
    AR,
    US,
    EPIC,
    FE,
    TASK,
    BUG
}
