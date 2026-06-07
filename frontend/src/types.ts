export type SessionStatus =
  | "INTAKE"
  | "CLARIFYING"
  | "OUTLINE_PENDING"
  | "OUTLINE_CONFIRMED"
  | "LEARNING"
  | "ASSESSMENT"
  | "COMPLETED";

export interface DiagnoseResult {
  sessionId: string;
  status: SessionStatus;
  needsClarification: boolean;
  questions: string[];
  profileSummary: string;
  profile: Record<string, unknown> | null;
  clarifyRound: number;
}

export interface OutlineNode {
  id: string;
  title: string;
  estimatedMinutes?: number;
  order?: number;
}

export interface OutlineStructure {
  title: string;
  totalMinutes?: number;
  nodes: OutlineNode[];
}

export interface OutlineResult {
  outlineId: string;
  version: number;
  confirmed: boolean;
  structure: OutlineStructure;
}

export interface Question {
  id: string;
  type: "single_choice" | "short_answer";
  stem: string;
  options?: string[];
  knowledgePoint?: string;
  difficulty?: string;
}

export interface AssessmentResult {
  assessmentId: string;
  questions: Question[];
}

export interface Weakness {
  knowledgePoint: string;
  title: string;
  severity: string;
  reason: string;
}

export interface GradeResult {
  assessmentId: string;
  score: number;
  maxScore: number;
  questionResults: { questionId: string; correct: boolean; feedback: string }[];
  weaknesses: Weakness[];
  nextSteps: string[];
  profile: Record<string, unknown> | null;
}

export interface PageSnapshot {
  pageId: string;
  outlineNodeId: string;
  title: string;
  status: string;
}
