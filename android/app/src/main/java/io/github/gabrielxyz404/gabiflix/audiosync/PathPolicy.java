package io.github.gabrielxyz404.gabiflix.audiosync;

/**
 * v4 passo 3 / X1: o que o CAMINHO da escolha da legenda já provou, para não gastar áudio onde ele não acrescenta nada. Sem Android; o Mac tem o mesmo código (AudioPathPolicy.swift) e os mesmos vetores.
 * Só vale para a referência de tempo EMBUTIDA no próprio ficheiro (a do hash tem ruído: nunca dispensa nada, ver o relatório do teste de 09/12).
 * (b) Havendo referência embutida e NENHUMA PT validada por ela (no teste real: 0 de 3 aceites, janelas só com ruído): fica só com a etapa 1 e a janela tardia; a etapa 2 (janelas longe do ponto e
 * troços) só corre se a etapa 1 mostrar estrutura por provar. Ligado.
 * (a) A PT validada por texto contra a embutida (16 de 21 aceites no teste real): a mesma dispensa da etapa 2. DESLIGADO (VALIDATED_SKIPS_FAR): repetido sobre os 48 títulos reais, converte aceites
 * da etapa 2 (#10, #87, #35...) em recusas à 3.ª janela, e com só 3 janelas as outras legendas aceitaram uma troca errada (#65); só vale a pena com um estado "o texto manda, o áudio não confirmou"
 * que não conte como recusa nem agende segunda tentativa.
 */
public final class PathPolicy {
    private PathPolicy() {}

    /** (a): a legenda validada por texto contra a embutida dispensa a etapa 2? (ver acima: desligado) */
    public static final boolean VALIDATED_SKIPS_FAR = false;

    /**
     * @param refEmbedded   a referência de tempo usada no alinhamento por texto foi uma legenda embutida de outro idioma (do próprio ficheiro)
     * @param chosenAligned a legenda analisada foi alinhada (validada) por texto contra essa referência
     * @param alignedCount  quantas legendas PT foram alinhadas (validadas) por texto
     * @return true = a etapa 2 não corre
     */
    public static boolean skipFarWindows(boolean refEmbedded, boolean chosenAligned, int alignedCount) {
        if (!refEmbedded) return false;
        return alignedCount <= 0 || (VALIDATED_SKIPS_FAR && chosenAligned);
    }
}
