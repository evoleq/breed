import Std

namespace Breed

/-- Abstract phase/authority model of the first reference protocol.
    Identity, revisions, evidence contents, budgets and effect delivery are not modeled here. -/
inductive Role where
  | human | reviewer | implementor
  deriving DecidableEq

inductive Work where
  | reviewerPlan | implementorPlan | reviewerDialogue | implementorDialogue
  | implement | review
  deriving DecidableEq

def actor : Work → Role
  | .reviewerPlan | .reviewerDialogue | .review => .reviewer
  | .implementorPlan | .implementorDialogue | .implement => .implementor

inductive Phase where
  | active (work : Work)
  | initialGate | planGate | finalGate | done | halted
  | question (resume : Work)
  deriving DecidableEq

structure State where
  phase : Phase
  approved : Bool
  deriving DecidableEq

def initial : State := ⟨.active .reviewerPlan, false⟩

def workRequiresApproval : Work → Bool
  | .implement | .review => true
  | _ => false

def requiresApproval : Phase → Bool
  | .active w | .question w => workRequiresApproval w
  | .finalGate | .done => true
  | _ => false

def Invariant (s : State) : Prop := requiresApproval s.phase = true → s.approved = true

/-- Abstract successful transitions. An approval here means an authenticated,
    correctly scoped human decision, not an arbitrary message claiming that role. -/
inductive Step : State → Role → State → Prop where
  | reviewerPlan (a : Bool) : Step ⟨.active .reviewerPlan, a⟩ .reviewer ⟨.initialGate, a⟩
  | initialApproval (a : Bool) : Step ⟨.initialGate, a⟩ .human ⟨.active .implementorPlan, a⟩
  | implementorPlan (a : Bool) : Step ⟨.active .implementorPlan, a⟩ .implementor ⟨.active .reviewerDialogue, a⟩
  | reviewerProposal (a : Bool) : Step ⟨.active .reviewerDialogue, a⟩ .reviewer ⟨.active .implementorDialogue, a⟩
  | implementorProposal (a : Bool) : Step ⟨.active .implementorDialogue, a⟩ .implementor ⟨.active .reviewerDialogue, a⟩
  | reviewerAgreement (a : Bool) : Step ⟨.active .reviewerDialogue, a⟩ .reviewer ⟨.planGate, a⟩
  | implementorAgreement (a : Bool) : Step ⟨.active .implementorDialogue, a⟩ .implementor ⟨.planGate, a⟩
  | planApproval (a : Bool) : Step ⟨.planGate, a⟩ .human ⟨.active .implement, true⟩
  | handover : Step ⟨.active .implement, true⟩ .implementor ⟨.active .review, true⟩
  | changes (a : Bool) : Step ⟨.active .review, a⟩ .reviewer ⟨.active .implement, a⟩
  | accepted (a : Bool) : Step ⟨.active .review, a⟩ .reviewer ⟨.finalGate, a⟩
  | finalApproval (a : Bool) : Step ⟨.finalGate, a⟩ .human ⟨.done, a⟩
  | ask (w : Work) (a : Bool) : Step ⟨.active w, a⟩ (actor w) ⟨.question w, a⟩
  | resolve (w : Work) (a : Bool) : Step ⟨.question w, a⟩ .human ⟨.active w, a⟩
  | stop (p : Phase) (a : Bool) : Step ⟨p, a⟩ .human ⟨.halted, a⟩
  | budgetStop (p : Phase) (a : Bool) (r : Role) : Step ⟨p, a⟩ r ⟨.halted, a⟩

theorem initial_invariant : Invariant initial := by
  simp [Invariant, initial, requiresApproval, workRequiresApproval]

theorem preserve {s t : State} {r : Role} (h : Step s r t)
    (inv : Invariant s) : Invariant t := by
  cases h <;> simp_all [Invariant, requiresApproval, workRequiresApproval]

theorem approval_requires_human {s t : State} {r : Role} (h : Step s r t)
    (before : s.approved = false) (after : t.approved = true) : r = .human := by
  cases h <;> simp_all

inductive Reachable : State → Prop where
  | start : Reachable initial
  | next {s t : State} {r : Role} : Reachable s → Step s r t → Reachable t

theorem reachable_invariant {s : State} (h : Reachable s) : Invariant s := by
  induction h with
  | start => exact initial_invariant
  | next _ step ih => exact preserve step ih

theorem implementation_requires_approval {s : State} (h : Reachable s)
    (p : s.phase = .active .implement) : s.approved = true := by
  apply reachable_invariant h
  simp [p, requiresApproval, workRequiresApproval]

/-- The project-defined verification boundary binds a receipt to the exact handover.
    Numeric identifiers abstract repository, contract, handover and commit identity. -/
namespace Verification
structure Target where
  repository : Nat
  contract : Nat
  handover : Nat
  commit : Nat
  deriving DecidableEq

structure Receipt where
  target : Target
  passed : Bool

inductive Outcome where
  | correction | review
  deriving DecidableEq

def accept (pending : Target) (receipt : Receipt) : Option Outcome :=
  if receipt.target = pending then
    some (if receipt.passed then .review else .correction)
  else none

theorem review_requires_matching_pass (pending : Target) (receipt : Receipt)
    (h : accept pending receipt = some .review) :
    receipt.target = pending ∧ receipt.passed = true := by
  by_cases same : receipt.target = pending
  · cases hp : receipt.passed <;> simp_all [accept]
  · simp [accept, same] at h

end Verification

end Breed
