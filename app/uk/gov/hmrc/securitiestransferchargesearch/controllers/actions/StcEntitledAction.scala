/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.securitiestransferchargesearch.controllers.actions

import play.api.Logging
import play.api.libs.json.Json
import play.api.mvc.*
import play.api.routing.Router
import uk.gov.hmrc.auth.core.retrieve.v2.Retrievals
import uk.gov.hmrc.auth.core.{AuthConnector, AuthorisationException, AuthorisedFunctions, Enrolments}
import uk.gov.hmrc.http.HeaderCarrier
import uk.gov.hmrc.play.http.HeaderCarrierConverter
import uk.gov.hmrc.securitiestransferchargesearch.config.AppConfig

import javax.inject.{Inject, Singleton}
import scala.concurrent.{ExecutionContext, Future}

/** Authenticates the caller and checks that they hold an activated STC enrolment whose STC ID matches the STC ID
  * they are asking about, before the controller (and so ETMP) is reached.
  *
  * Usage: `stcEntitledAction(stcId).async { request => ... }`
  *
  *  - no valid session: 401
  *  - no activated STC enrolment, or its STC ID differs from `stcId`: 403
  */
@Singleton
class StcEntitledAction @Inject()(
  override val authConnector: AuthConnector,
  appConfig: AppConfig,
  parser: BodyParsers.Default
)(implicit ec: ExecutionContext)
    extends AuthorisedFunctions
    with Logging:

  def apply(stcId: String): ActionBuilder[Request, AnyContent] =
    new ActionBuilder[Request, AnyContent]:
      override val parser: BodyParser[AnyContent] = StcEntitledAction.this.parser
      override protected val executionContext: ExecutionContext = ec

      override def invokeBlock[A](request: Request[A], block: Request[A] => Future[Result]): Future[Result] =
        given HeaderCarrier = HeaderCarrierConverter.fromRequest(request)

        authorised().retrieve(Retrievals.allEnrolments) { enrolments =>
          if isEntitled(enrolments, stcId) then block(request)
          else
            // The endpoint name, not the path, so the STC ID is not written to the logs.
            val endpoint = request.attrs.get(Router.Attrs.HandlerDef).map(_.method).getOrElse("unknown")
            logger.warn(s"Caller is not entitled to the requested STC ID (endpoint: $endpoint)")
            Future.successful(Results.Forbidden(Json.obj("error" -> StcEntitledAction.NotEntitledMessage)))
        }.recover { case _: AuthorisationException =>
          Results.Unauthorized(Json.obj("error" -> "User is not authorised"))
        }

  private def isEntitled(enrolments: Enrolments, stcId: String): Boolean =
    // A caller can hold several STC enrolments (one per STC ID), so look at all of them, not just the first.
    enrolments.enrolments.exists { enrolment =>
      enrolment.key == appConfig.stcEnrolmentKey &&
        enrolment.isActivated &&
        enrolment.getIdentifier(appConfig.stcEnrolmentIdentifier).exists(_.value == stcId)
    }

object StcEntitledAction:
  val NotEntitledMessage: String = "not entitled to the requested STC ID"
