package com.fiap.mecanica.atendimento.adapter.out.notification;

import com.fiap.mecanica.atendimento.application.port.out.AtendimentoMetricasGateway;
import com.fiap.mecanica.atendimento.application.port.out.NotificationGateway;
import com.fiap.mecanica.atendimento.application.port.out.TemplateGateway;
import com.fiap.mecanica.atendimento.domain.CodigoTemplate;
import com.fiap.mecanica.atendimento.domain.TemplateNotificacao;
import com.fiap.mecanica.atendimento.exception.TemplateNotFound;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;


@Component
public class EmailNotificationGateway implements NotificationGateway {

    private static final Logger LOGGER = LoggerFactory.getLogger(EmailNotificationGateway.class);
    private static final String DESATIVADO = "skip";

    private final TemplateGateway templateGateway;
    private final JavaMailSender mailSender;
    private final String emailAtualizacoes;
    private final String emailRemetente;
    private final AtendimentoMetricasGateway metricasGateway;

    public EmailNotificationGateway(TemplateGateway templateGateway,
                                     JavaMailSender mailSender,
                                     @Value("${notificacao.email-atualizacoes}") String emailAtualizacoes,
                                     @Value("${notificacao.email-remetente}") String emailRemetente,
                                     AtendimentoMetricasGateway metricasGateway) {
        this.templateGateway = templateGateway;
        this.mailSender = mailSender;
        this.emailAtualizacoes = emailAtualizacoes;
        this.emailRemetente = emailRemetente;
        this.metricasGateway = metricasGateway;
    }

    @Async
    @Override
    public void notificarCliente(CodigoTemplate template, String email, String... args) {
        enviar(template, email, args);
    }

    @Async
    @Override
    public void notificarFuncionarios(CodigoTemplate template, String... args) {
        enviar(template, emailAtualizacoes, args);
    }

    private void enviar(CodigoTemplate template, String destinatario, String... args) {
        if (DESATIVADO.equals(emailRemetente) || DESATIVADO.equals(destinatario)) return;

        try {
            SimpleMailMessage mensagem = new SimpleMailMessage();
            mensagem.setFrom(emailRemetente);
            mensagem.setTo(destinatario);
            mensagem.setSubject(template.name());
            mensagem.setText(formatarConteudo(buscarTemplate(template).getConteudo(), args));
            mailSender.send(mensagem);
        } catch (RuntimeException ex) {
            metricasGateway.registrarFalhaNotificacao();
            LOGGER.error("Falha ao enviar notificação por e-mail. destinatario={}, assunto={}",
                    mascararEmail(destinatario), template.name(), ex);
        }
    }

    private static String mascararEmail(String email) {
        int arroba = email == null ? -1 : email.indexOf('@');
        if (arroba < 1) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(arroba);
    }

    private TemplateNotificacao buscarTemplate(CodigoTemplate template) {
        return templateGateway.buscarPorCodigo(template.name())
                .orElseThrow(() -> new TemplateNotFound(template));
    }

    private String formatarConteudo(String conteudo, String... args) {
        if (args == null || args.length == 0) {
            return conteudo;
        }
        return String.format(conteudo, (Object[]) args);
    }
}
