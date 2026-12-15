package com.vellum.latex.engine

data class LatexSymbol(
    val glyph: String,
    val command: String,
    val name: String,
    val category: String,
    val keywords: String
)

object SymbolCatalog {
    val categories = listOf(
        "Greek", "Operators", "Relations", "Arrows", "Calculus", "Sets & Logic", "Delimiters", "Accents", "Chemistry"
    )

    val all: List<LatexSymbol> = listOf(
        LatexSymbol("α", "\\alpha", "Alpha", "Greek", "alpha greek"),
        LatexSymbol("β", "\\beta", "Beta", "Greek", "beta greek"),
        LatexSymbol("γ", "\\gamma", "Gamma", "Greek", "gamma greek"),
        LatexSymbol("δ", "\\delta", "Delta", "Greek", "delta greek"),
        LatexSymbol("ε", "\\varepsilon", "Epsilon", "Greek", "epsilon small greek"),
        LatexSymbol("ζ", "\\zeta", "Zeta", "Greek", "zeta greek"),
        LatexSymbol("η", "\\eta", "Eta", "Greek", "eta learning rate greek"),
        LatexSymbol("θ", "\\theta", "Theta", "Greek", "theta angle parameter greek"),
        LatexSymbol("λ", "\\lambda", "Lambda", "Greek", "lambda eigenvalue wavelength"),
        LatexSymbol("μ", "\\mu", "Mu", "Greek", "mu mean micro"),
        LatexSymbol("ν", "\\nu", "Nu", "Greek", "nu frequency"),
        LatexSymbol("ξ", "\\xi", "Xi", "Greek", "xi greek"),
        LatexSymbol("π", "\\pi", "Pi", "Greek", "pi circle constant"),
        LatexSymbol("ρ", "\\rho", "Rho", "Greek", "rho density correlation"),
        LatexSymbol("σ", "\\sigma", "Sigma", "Greek", "sigma standard deviation"),
        LatexSymbol("τ", "\\tau", "Tau", "Greek", "tau time torque"),
        LatexSymbol("φ", "\\varphi", "Phi", "Greek", "phi golden angle"),
        LatexSymbol("χ", "\\chi", "Chi", "Greek", "chi squared"),
        LatexSymbol("ψ", "\\psi", "Psi", "Greek", "psi wave function"),
        LatexSymbol("ω", "\\omega", "Omega", "Greek", "omega angular frequency"),
        LatexSymbol("Γ", "\\Gamma", "Capital Gamma", "Greek", "gamma capital function"),
        LatexSymbol("Δ", "\\Delta", "Capital Delta", "Greek", "delta change difference laplacian"),
        LatexSymbol("Θ", "\\Theta", "Capital Theta", "Greek", "theta big complexity"),
        LatexSymbol("Λ", "\\Lambda", "Capital Lambda", "Greek", "lambda diagonal matrix"),
        LatexSymbol("Σ", "\\Sigma", "Capital Sigma", "Greek", "sigma covariance sum"),
        LatexSymbol("Φ", "\\Phi", "Capital Phi", "Greek", "phi flux cdf"),
        LatexSymbol("Ψ", "\\Psi", "Capital Psi", "Greek", "psi state"),
        LatexSymbol("Ω", "\\Omega", "Capital Omega", "Greek", "omega sample space ohm"),

        LatexSymbol("±", "\\pm", "Plus-Minus", "Operators", "plus minus error"),
        LatexSymbol("∓", "\\mp", "Minus-Plus", "Operators", "minus plus"),
        LatexSymbol("×", "\\times", "Cross / Times", "Operators", "multiply cross product times"),
        LatexSymbol("·", "\\cdot", "Center Dot", "Operators", "dot product multiply"),
        LatexSymbol("÷", "\\div", "Division", "Operators", "divide division"),
        LatexSymbol("∘", "\\circ", "Composition", "Operators", "compose circle function"),
        LatexSymbol("⊗", "\\otimes", "Tensor Product", "Operators", "tensor kronecker product"),
        LatexSymbol("⊕", "\\oplus", "Direct Sum", "Operators", "direct sum xor"),
        LatexSymbol("∗", "\\ast", "Convolution Star", "Operators", "asterisk star convolution"),
        LatexSymbol("√", "\\sqrt{•}", "Square Root", "Operators", "square root radical"),
        LatexSymbol("a/b", "\\frac{•}{•}", "Fraction", "Operators", "fraction divide ratio"),
        LatexSymbol("nCk", "\\binom{•}{•}", "Binomial", "Operators", "choose binomial combination"),

        LatexSymbol("≤", "\\le", "Less or Equal", "Relations", "less than equal leq"),
        LatexSymbol("≥", "\\ge", "Greater or Equal", "Relations", "greater than equal geq"),
        LatexSymbol("≠", "\\neq", "Not Equal", "Relations", "not equal different"),
        LatexSymbol("≈", "\\approx", "Approximately", "Relations", "approximately approx near"),
        LatexSymbol("≡", "\\equiv", "Equivalent", "Relations", "congruent modulo identical equivalent"),
        LatexSymbol("∼", "\\sim", "Distributed / Similar", "Relations", "similar distributed tilde"),
        LatexSymbol("≃", "\\simeq", "Asymptotically Equal", "Relations", "simeq isomorphic"),
        LatexSymbol("≅", "\\cong", "Congruent", "Relations", "congruent geometry isomorphic"),
        LatexSymbol("∝", "\\propto", "Proportional", "Relations", "proportional to"),
        LatexSymbol("≪", "\\ll", "Much Less", "Relations", "much less smaller"),
        LatexSymbol("≫", "\\gg", "Much Greater", "Relations", "much greater larger"),
        LatexSymbol("⊥", "\\perp", "Perpendicular", "Relations", "orthogonal perpendicular independent"),
        LatexSymbol("∥", "\\parallel", "Parallel", "Relations", "parallel lines"),
        LatexSymbol("≔", "\\coloneqq", "Defined As", "Relations", "define assign colon equal"),

        LatexSymbol("→", "\\to", "Right Arrow", "Arrows", "to maps arrow right limit"),
        LatexSymbol("←", "\\leftarrow", "Left Arrow", "Arrows", "left arrow assign"),
        LatexSymbol("↔", "\\leftrightarrow", "Double Arrow", "Arrows", "both directions"),
        LatexSymbol("⇒", "\\implies", "Implies", "Arrows", "implies therefore double right"),
        LatexSymbol("⇐", "\\impliedby", "Implied By", "Arrows", "implied by"),
        LatexSymbol("⇔", "\\iff", "If and Only If", "Arrows", "iff equivalent bidirectional"),
        LatexSymbol("↦", "\\mapsto", "Maps To", "Arrows", "mapsto function element"),
        LatexSymbol("↗", "\\nearrow", "Northeast Arrow", "Arrows", "increasing up right"),
        LatexSymbol("↘", "\\searrow", "Southeast Arrow", "Arrows", "decreasing down right"),
        LatexSymbol("↪", "\\hookrightarrow", "Injection Hook", "Arrows", "inclusion embedding hook"),

        LatexSymbol("∑", "\\sum_{•}^{•}", "Summation", "Calculus", "sum series sigma"),
        LatexSymbol("∏", "\\prod_{•}^{•}", "Product", "Calculus", "product pi"),
        LatexSymbol("∫", "\\int_{•}^{•}", "Integral", "Calculus", "integral integrate"),
        LatexSymbol("∬", "\\iint", "Double Integral", "Calculus", "double surface integral"),
        LatexSymbol("∮", "\\oint", "Contour Integral", "Calculus", "closed loop contour integral"),
        LatexSymbol("∂", "\\partial", "Partial Derivative", "Calculus", "partial derivative boundary"),
        LatexSymbol("∇", "\\nabla", "Nabla / Gradient", "Calculus", "gradient divergence curl del nabla"),
        LatexSymbol("∞", "\\infty", "Infinity", "Calculus", "infinity endless"),
        LatexSymbol("lim", "\\lim_{• \\to •}", "Limit", "Calculus", "limit approaches"),
        LatexSymbol("d/dx", "\\frac{\\mathrm{d}•}{\\mathrm{d}•}", "Derivative", "Calculus", "derivative differential"),
        LatexSymbol("∂/∂x", "\\frac{\\partial •}{\\partial •}", "Partial Fraction", "Calculus", "partial derivative fraction"),
        LatexSymbol("ℓ", "\\ell", "Script L", "Calculus", "ell loss length"),

        LatexSymbol("∈", "\\in", "Element Of", "Sets & Logic", "in belongs member element"),
        LatexSymbol("∉", "\\notin", "Not Element Of", "Sets & Logic", "not in"),
        LatexSymbol("⊂", "\\subset", "Proper Subset", "Sets & Logic", "subset contained"),
        LatexSymbol("⊆", "\\subseteq", "Subset or Equal", "Sets & Logic", "subseteq subset"),
        LatexSymbol("∪", "\\cup", "Union", "Sets & Logic", "union or cup"),
        LatexSymbol("∩", "\\cap", "Intersection", "Sets & Logic", "intersection and cap"),
        LatexSymbol("∅", "\\emptyset", "Empty Set", "Sets & Logic", "empty null set"),
        LatexSymbol("∖", "\\setminus", "Set Difference", "Sets & Logic", "set difference minus"),
        LatexSymbol("∀", "\\forall", "For All", "Sets & Logic", "for all universal quantifier"),
        LatexSymbol("∃", "\\exists", "There Exists", "Sets & Logic", "exists existential quantifier"),
        LatexSymbol("¬", "\\neg", "Logical Not", "Sets & Logic", "not negation logic"),
        LatexSymbol("∧", "\\land", "Logical And", "Sets & Logic", "and conjunction"),
        LatexSymbol("∨", "\\lor", "Logical Or", "Sets & Logic", "or disjunction"),
        LatexSymbol("∴", "\\therefore", "Therefore", "Sets & Logic", "therefore conclusion"),
        LatexSymbol("∵", "\\because", "Because", "Sets & Logic", "because reason"),
        LatexSymbol("ℝ", "\\mathbb{R}", "Real Numbers", "Sets & Logic", "reals set R"),
        LatexSymbol("ℕ", "\\mathbb{N}", "Natural Numbers", "Sets & Logic", "naturals set N"),
        LatexSymbol("ℤ", "\\mathbb{Z}", "Integers", "Sets & Logic", "integers set Z"),
        LatexSymbol("ℂ", "\\mathbb{C}", "Complex Numbers", "Sets & Logic", "complex set C"),
        LatexSymbol("𝔼", "\\mathbb{E}", "Expectation", "Sets & Logic", "expected value probability"),
        LatexSymbol("ℙ", "\\mathbb{P}", "Probability", "Sets & Logic", "probability measure"),

        LatexSymbol("( )", "\\left( • \\right)", "Auto Parentheses", "Delimiters", "parentheses brackets auto"),
        LatexSymbol("[ ]", "\\left[ • \\right]", "Auto Square Brackets", "Delimiters", "square brackets"),
        LatexSymbol("{ }", "\\left\\{ • \\right\\}", "Auto Curly Braces", "Delimiters", "set curly braces"),
        LatexSymbol("|·|", "\\left| • \\right|", "Absolute Value", "Delimiters", "absolute value modulus"),
        LatexSymbol("‖·‖", "\\left\\| • \\right\\|", "Norm", "Delimiters", "norm vector magnitude"),
        LatexSymbol("⟨·,·⟩", "\\left\\langle •, • \\right\\rangle", "Inner Product", "Delimiters", "inner dot bra ket angle"),
        LatexSymbol("|ψ⟩", "\\ket{•}", "Dirac Ket", "Delimiters", "ket quantum dirac state"),
        LatexSymbol("⟨ψ|", "\\bra{•}", "Dirac Bra", "Delimiters", "bra quantum dirac state"),
        LatexSymbol("⌊·⌋", "\\lfloor • \\rfloor", "Floor", "Delimiters", "floor round down"),
        LatexSymbol("⌈·⌉", "\\lceil • \\rceil", "Ceiling", "Delimiters", "ceil ceiling round up"),

        LatexSymbol("x̂", "\\hat{•}", "Hat Estimator", "Accents", "hat estimate unit vector"),
        LatexSymbol("x̄", "\\bar{•}", "Overbar / Mean", "Accents", "bar mean conjugate"),
        LatexSymbol("x̃", "\\tilde{•}", "Tilde", "Accents", "tilde approx"),
        LatexSymbol("x⃗", "\\vec{•}", "Vector Arrow", "Accents", "vector arrow"),
        LatexSymbol("ẋ", "\\dot{•}", "Time Derivative Dot", "Accents", "dot time derivative velocity"),
        LatexSymbol("ẍ", "\\ddot{•}", "Second Time Dot", "Accents", "double dot acceleration"),
        LatexSymbol("x̅", "\\overline{•}", "Overline", "Accents", "overline closure conjugate"),
        LatexSymbol("x̲", "\\underline{•}", "Underline", "Accents", "underline"),

        LatexSymbol("H₂O", "\\ce{H2O}", "Chemical Formula", "Chemistry", "chem water molecule mhchem"),
        LatexSymbol("⇌", "\\ce{<=>}", "Equilibrium Arrow", "Chemistry", "equilibrium reversible reaction"),
        LatexSymbol("⟶", "\\ce{->[•]}", "Reaction Arrow", "Chemistry", "yields catalyst reaction"),
        LatexSymbol("SO₄²⁻", "\\ce{SO4^{2-}}", "Ion Charge", "Chemistry", "ion sulfate charge")
    )

    fun search(query: String, category: String?): List<LatexSymbol> {
        val q = query.trim().lowercase()
        return all.filter { sym ->
            val catOk = category == null || category == "All" || sym.category == category
            val qOk = q.isEmpty() ||
                sym.name.lowercase().contains(q) ||
                sym.command.lowercase().contains(q) ||
                sym.keywords.lowercase().contains(q) ||
                sym.glyph.contains(q)
            catOk && qOk
        }
    }
}
