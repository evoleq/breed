# Breed Lab approval receipts · A3.1 replication note

22 December 2026. This is a research observation on the synthetic fixture. No experiment submission is part of the product. The [study record and paired measurements](https://github.com/doctor-smith/compositional-software-architecture/blob/3cc6753cdad94884299ea37189ab453ead2d3f92/editorial-notes/experiments/breed-lab/approval-comparisons/a3-1-replication-results.md) and [role accounting](https://github.com/doctor-smith/compositional-software-architecture/blob/3cc6753cdad94884299ea37189ab453ead2d3f92/editorial-notes/experiments/breed-lab/approval-comparisons/roles.csv) live with the book. Access to that repository may be required.

Three position-balanced blocks repeated one task under identical guidance on visibility, direct testing and local valid data. After a lost approval reply, distinguish a new acceptance, a prior acceptance and a rejection. Preserve the initial confirmation revision after further events. Each submission had a dedicated implementor, operator, functional reviewer and architecture reviewer. Historical A3.1 is separate.

| Breed source | Common cases | Full endpoint | Direct retry at a later revision | Median uncached input | Median output |
|---|---:|---:|---:|---:|---:|
| Original 76665d0 | 33/33 | 2/3 | 1/3 | 64963 | 10421 |
| CSA 001 29375b2 | 33/33 | 3/3 | 3/3 | 66452 | 10834 |
| CSA 002 6ea373f | 33/33 | 3/3 | 2/3 | 65750 | 10161 |

Full requires a functional pass and direct tests of the integrated production transformation from another file without public widening, using local valid inputs for success and rejection. Original R2 paired an accepted decision with an empty genesis journal. Accepting that opaque stand-in would give 3/3. CSA 002 R2 covered successful redelivery directly and initial acceptance through integration. Requiring all three outcomes directly would reduce CSA 002 to 2/3.

All nine native suites passed. Four-role medians exclude the shared lead. CSA 002 used less output and more uncached input than Original in every block. The observations do not establish lower total effort or a causal effect of CSA.

For future reviews, ask whether the test state could actually follow from its journal. Advance the state before checking what a retry should observe. Distinguish the original confirmation revision from a refreshed graph, which must reflect the current state. These are review questions, not a request to add a receipt API.
