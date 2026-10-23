package br.com.lifeflow.category;

import static br.com.lifeflow.category.CategoryType.EXPENSE;
import static br.com.lifeflow.category.CategoryType.INCOME;

import java.util.List;

/** Categorias criadas para cada novo usuário (e restauráveis sob demanda). */
final class DefaultCategories {

    record Group(String name, CategoryType type, String color, String icon, List<String> children) { }

    static final List<Group> ALL = List.of(
            new Group("Moradia", EXPENSE, "#5B4BC4", "home",
                    List.of("Aluguel", "Condomínio", "Energia", "Água", "Gás", "Internet", "Manutenção")),
            new Group("Alimentação", EXPENSE, "#B45309", "utensils",
                    List.of("Mercado", "Restaurante", "Delivery", "Lanches")),
            new Group("Transporte", EXPENSE, "#0F6E8C", "car",
                    List.of("Combustível", "Transporte público", "Aplicativos de transporte", "Manutenção", "Estacionamento")),
            new Group("Saúde", EXPENSE, "#B4234A", "heart-pulse",
                    List.of("Consultas", "Exames", "Farmácia", "Plano de saúde")),
            new Group("Educação", EXPENSE, "#3B5FC0", "graduation-cap",
                    List.of("Faculdade", "Cursos", "Livros", "Materiais")),
            new Group("Lazer", EXPENSE, "#8A3FB0", "party-popper",
                    List.of("Jogos", "Cinema", "Viagens", "Eventos")),
            new Group("Pessoal", EXPENSE, "#A33C7C", "user",
                    List.of("Roupas", "Calçados", "Higiene", "Presentes")),
            new Group("Tecnologia", EXPENSE, "#475569", "laptop",
                    List.of("Hardware", "Software", "Jogos", "Assinaturas")),
            new Group("Renda", INCOME, "#14704A", "banknote",
                    List.of("Salário", "Freelance", "Serviços", "Rendimentos", "Reembolsos")));

    private DefaultCategories() { }
}
