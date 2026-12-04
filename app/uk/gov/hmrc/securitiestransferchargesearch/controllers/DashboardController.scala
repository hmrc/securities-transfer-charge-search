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

package uk.gov.hmrc.securitiestransferchargesearch.controllers

import play.api.Logging
import play.api.libs.json.{Json, Writes}
import play.api.mvc.{Action, AnyContent, ControllerComponents, Result}
import uk.gov.hmrc.http.HeaderCarrier
import uk.gov.hmrc.play.bootstrap.backend.controller.BackendController
import uk.gov.hmrc.play.http.HeaderCarrierConverter
import uk.gov.hmrc.securitiestransferchargesearch.controllers.actions.StcEntitledAction
import uk.gov.hmrc.securitiestransferchargesearch.models.TransactionSummaryResult
import uk.gov.hmrc.securitiestransferchargesearch.services.DashboardService

import javax.inject.{Inject, Singleton}
import scala.concurrent.{ExecutionContext, Future}

@Singleton
class DashboardController @Inject()(
  cc: ControllerComponents,
  dashboardService: DashboardService,
  stcEntitledAction: StcEntitledAction
)(implicit ec: ExecutionContext) extends BackendController(cc) with Logging:

  def getRecentTransactions(stcId: String): Action[AnyContent] =
    entitled(stcId)(dashboardService.getRecentTransactions(stcId))

  def getReadyToPayTransactions(stcId: String): Action[AnyContent] =
    entitled(stcId)(dashboardService.getReadyToPayTransactions(stcId))

  def getOverdueTransactions(stcId: String): Action[AnyContent] =
    entitled(stcId)(dashboardService.getOverdueTransactions(stcId))

  def getContingentTransactions(stcId: String): Action[AnyContent] =
    entitled(stcId)(dashboardService.getContingentTransactions(stcId))

  def getSubmissionSummary(stcId: String, submissionId: String): Action[AnyContent] =
    entitled(stcId)(dashboardService.getSubmissionSummary(stcId, submissionId))

  private def entitled(stcId: String)(
    call: HeaderCarrier ?=> Future[TransactionSummaryResult]
  ): Action[AnyContent] =
    stcEntitledAction(stcId).async { request =>
      given HeaderCarrier = HeaderCarrierConverter.fromRequest(request)
      call.map { result =>
        // 206 tells the caller ETMP truncated the data to the most recent records; the body is the same shape as a 200.
        val status = if result.truncated then PartialContent else Ok
        status(Json.toJson(result.response))
      }.recover(handleErrors)
    }

  // The detail is logged by the service; callers only get a generic message so ETMP internals are not exposed.
  private def handleErrors: PartialFunction[Throwable, Result] =
    case e: Exception =>
      logger.error("Failed to retrieve transactions", e)
      InternalServerError(Json.obj("error" -> "Unable to retrieve transactions"))
